package com.company.report.telemetry.adapter.out;

import com.company.report.access.application.usecase.ReportAccessService;
import com.company.report.shared.KeysetCursor;
import com.company.report.shared.ScopePath;
import com.company.report.shared.adapter.out.ReportQueryTimeout;
import com.company.report.shared.application.*;
import com.company.report.shared.application.port.DatasetVersionReader;
import com.company.report.shared.application.port.ReportCache;
import com.company.report.shared.adapter.out.NoReportCache;
import com.fasterxml.jackson.databind.*;
import java.util.function.Supplier;
import com.company.report.telemetry.application.TelemetryReadResult;
import com.company.report.telemetry.application.port.TelemetryReportReadPort;
import com.company.report.telemetry.application.usecase.BuildTelemetryDailySnapshotService;
import com.company.report.telemetry.application.usecase.TelemetryDayService;
import com.company.report.telemetry.domain.*;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionException;
import org.springframework.transaction.support.TransactionTemplate;
import java.time.*;
import java.util.List;
import java.util.function.Function;

public class PostgresTelemetryReportReader implements TelemetryReportReadPort {
    private final JdbcTemplate jdbc;
    private final ReportAccessService access;
    private final DatasetVersionReader versions;
    private final TelemetryDayService queries;
    private final TransactionTemplate tx;
    private final ReportCache cache;
    private final ObjectMapper json;
    private final Function<LocalDate,DatasetVersion> projection;

    public PostgresTelemetryReportReader(JdbcTemplate jdbc, ReportAccessService access,
            DatasetVersionReader versions, TelemetryDayService queries) {
        this(jdbc, access, versions, queries, new NoReportCache(), new ObjectMapper().findAndRegisterModules());
    }
    public PostgresTelemetryReportReader(JdbcTemplate jdbc, ReportAccessService access,
            DatasetVersionReader versions, TelemetryDayService queries, ReportCache cache, ObjectMapper json) {
        this(jdbc,access,versions,queries,cache,json,day->null);
    }
    public PostgresTelemetryReportReader(JdbcTemplate jdbc,ReportAccessService access,DatasetVersionReader versions,
            TelemetryDayService queries,ReportCache cache,ObjectMapper json,Function<LocalDate,DatasetVersion> projection) {
        this.projection=projection;
        this.cache = cache;
        this.json = json.copy().setPropertyNamingStrategy(PropertyNamingStrategies.LOWER_CAMEL_CASE)
                .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
                .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES);
        this.jdbc = jdbc;
        this.access = access;
        this.versions = versions;
        this.queries = queries;
        tx = new TransactionTemplate(new DataSourceTransactionManager(jdbc.getDataSource()));
        tx.setReadOnly(true);
        tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        tx.setIsolationLevel(TransactionDefinition.ISOLATION_REPEATABLE_READ);
        tx.setTimeout(15);
    }

    private record Read(TelemetryDayQuery query, Instant started, DatasetVersion fleet, DatasetVersion telemetry, DatasetVersion projection) {
        <T> TelemetryReadResult<T> result(T data, String cursor) {
            return new TelemetryReadResult<>(data, started, fleet, telemetry, cursor,projection);
        }
    }

    private <T> T read(long caller, ScopePath scope, LocalDate day, Function<Read,T> query) {
        try {
            return ReportQueryTimeout.run(() -> tx.execute(ignored -> {
                jdbc.execute("SET LOCAL statement_timeout = '5s'");
                Instant started = jdbc.queryForObject("SELECT transaction_timestamp()", (rs,i) -> rs.getTimestamp(1).toInstant());
                var filter = access.filterFor(caller, scope);
                var fleet = versions.current(JobNames.FLEET_VEHICLE_SNAPSHOT, day, day);
                var telemetry = versions.current(BuildTelemetryDailySnapshotService.JOB_NAME, day, day);
                return query.apply(new Read(new TelemetryDayQuery(day, filter), started, fleet, telemetry,projection.apply(day)));
            }));
        } catch (DataAccessResourceFailureException | TransactionException ex) {
            throw new OperationsUnavailableException("telemetry report database unavailable, retry later");
        }
    }

    private <T> T cached(Read r, String request, Class<T> type, Supplier<T> query) {
        if (r.fleet().rebuilding() || r.telemetry().rebuilding()
                || r.fleet().revision() == 0 || r.telemetry().revision() == 0) return query.get();
        String key = "telemetry-v1|" + request + "|" + r.query().day() + "|" + r.query().scope().path()
                + "|" + r.query().scope().includeDescendants() + "|" + r.fleet().revision() + "|" + r.telemetry().revision()
                + "|" + r.fleet().token() + "|" + r.telemetry().token()+"|"+(r.projection()==null?"raw":r.projection().revision());
        var found = cache.get(BuildTelemetryDailySnapshotService.JOB_NAME, key);
        if (found.isPresent()) {
            try {
                T value = json.readValue(found.get(), type);
                if (value == null) throw new IllegalArgumentException("empty cache value");
                if (value instanceof TelemetryDayMetric d && (!r.query().day().equals(d.day())
                        || !r.query().scope().path().equals(d.scope()))) throw new IllegalArgumentException("cache context mismatch");
                if (value instanceof TelemetryVehiclePage p && p.items().stream().anyMatch(v -> !r.query().day().equals(v.day())
                        || v.owningTenantPath() == null || !r.query().scope().covers(v.owningTenantPath())))
                    throw new IllegalArgumentException("cache context mismatch");
                return value;
            } catch (com.fasterxml.jackson.core.JsonProcessingException | IllegalArgumentException ex) {
                // Corrupt payload is a miss. Do not evict unrelated scopes or swallow a database query failure.
            }
        }
        T value = query.get();
        try { cache.put(BuildTelemetryDailySnapshotService.JOB_NAME, key, json.writeValueAsString(value)); }
        catch (com.fasterxml.jackson.core.JsonProcessingException ex) { /* Serialization failure keeps the DB result. */ }
        return value;
    }

    @Override public TelemetryReadResult<TelemetryDayMetric> daily(long caller, ScopePath scope, LocalDate day) {
        return read(caller, scope, day, r -> r.result(cached(r, "daily", TelemetryDayMetric.class,
                () -> queries.daily(r.query())), null));
    }

    @Override public TelemetryReadResult<List<TelemetryVehicleItem>> vehicles(long caller, ScopePath scope,
            LocalDate day, TelemetryStatus status, String cursor, int pageSize) {
        if (pageSize < 1 || pageSize > 200) throw new IllegalArgumentException("page_size must be 1..200");
        return read(caller, scope, day, r -> {
            if (r.fleet().rebuilding() || r.telemetry().rebuilding())
                throw new OperationsUnavailableException("telemetry sources are rebuilding, retry pagination later");
            String fingerprint = KeysetCursor.fingerprint(day, r.query().scope().path(),
                    r.query().scope().includeDescendants(), status, r.fleet().token(), r.telemetry().token(), r.fleet().revision(), r.telemetry().revision(),
                    r.projection()==null?"raw":r.projection().revision());
            Long after = null;
            if (cursor != null) {
                var decoded = KeysetCursor.decode(cursor, "VEHICLE_ID", fingerprint);
                if (decoded.lastValue() != 0 || decoded.lastId() < 1) throw new IllegalArgumentException("invalid vehicle cursor");
                after = decoded.lastId();
            }
            Long position = after;
            var page = cached(r, "vehicles|" + status + "|" + position + "|" + pageSize, TelemetryVehiclePage.class,
                    () -> queries.vehicles(r.query(), status, position, pageSize));
            String next = page.nextVehicleId() == null ? null :
                    new KeysetCursor("VEHICLE_ID", 0, page.nextVehicleId(), fingerprint).encode();
            return r.result(page.items(), next);
        });
    }
}

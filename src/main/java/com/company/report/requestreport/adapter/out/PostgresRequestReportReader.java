package com.company.report.requestreport.adapter.out;

import com.company.report.access.application.usecase.ReportAccessService;
import com.company.report.requestreport.application.RequestReadResult;
import com.company.report.requestreport.application.port.RequestReportReadPort;
import com.company.report.requestreport.application.usecase.RequestReportService;
import com.company.report.requestreport.domain.*;
import com.company.report.shared.ScopePath;
import com.company.report.shared.adapter.out.ReportQueryTimeout;
import com.company.report.shared.application.*;
import com.company.report.shared.application.port.*;
import com.fasterxml.jackson.databind.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionException;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.dao.DataAccessResourceFailureException;
import java.time.*;
import java.util.*;
import java.util.function.Function;

/** Grants, version, cached rows and query rows belong to one repeatable-read snapshot. */
public class PostgresRequestReportReader implements RequestReportReadPort {
    private final JdbcTemplate jdbc;
    private final ReportAccessService access;
    private final RequestReportService queries;
    private final DatasetVersionReader versions;
    private final ReportCache cache;
    private final ObjectMapper json;
    private final TransactionTemplate tx;
    private static final ZoneId ZONE = ZoneId.of("Asia/Ho_Chi_Minh");

    public PostgresRequestReportReader(JdbcTemplate jdbc, ReportAccessService access, RequestReportService queries,
            DatasetVersionReader versions, ReportCache cache, ObjectMapper json) {
        this.jdbc=jdbc; this.access=access; this.queries=queries; this.versions=versions; this.cache=cache;
        this.json=json.copy().setPropertyNamingStrategy(PropertyNamingStrategies.LOWER_CAMEL_CASE)
                .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
                .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES);
        tx=new TransactionTemplate(new DataSourceTransactionManager(jdbc.getDataSource()));
        tx.setReadOnly(true); tx.setIsolationLevel(TransactionDefinition.ISOLATION_REPEATABLE_READ);
        tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW); tx.setTimeout(15);
    }

    private <T> RequestReadResult<T> read(long caller, ScopePath scope, Instant from, Instant to,
            String component, String route, String endpoint, int limit, Class<T> type,
            Function<RequestReportQuery,List<T>> query) {
        try {
            return ReportQueryTimeout.run(() -> tx.execute(ignored -> {
                jdbc.execute("SET LOCAL statement_timeout='5s'");
                var filter=new RequestReportQuery(from,to,access.filterFor(caller,scope),component,route);
                var version=versions.current("request_log",from.atZone(ZONE).toLocalDate(),to.minusNanos(1).atZone(ZONE).toLocalDate());
                Instant generated=jdbc.queryForObject("SELECT transaction_timestamp()",(rs,i)->rs.getTimestamp(1).toInstant());
                String key;
                try { key=json.writeValueAsString(Arrays.asList("request-v1",endpoint,scope.toString(),filter.scope().includeDescendants(),from,to,component,route,limit,version.revision())); }
                catch (com.fasterxml.jackson.core.JsonProcessingException ex) { throw new IllegalStateException(ex); }
                var listType=json.getTypeFactory().constructCollectionType(List.class,type);
                List<T> rows=null;
                if (version.revision()>0) {
                    var hit=cache.get("request_log",key);
                    if(hit.isPresent()) try {
                        rows=json.readValue(hit.get(),listType);
                        if(rows==null || rows.stream().anyMatch(Objects::isNull) || rows.size()>limit) rows=null;
                    } catch(com.fasterxml.jackson.core.JsonProcessingException | IllegalArgumentException ex) { rows=null; }
                }
                if(rows==null) {
                    rows=query.apply(filter);
                    if(version.revision()>0) try { cache.put("request_log",key,json.writeValueAsString(rows)); }
                    catch(com.fasterxml.jackson.core.JsonProcessingException ex) { /* Keep database result. */ }
                }
                return new RequestReadResult<>(List.copyOf(rows),version,generated);
            }));
        } catch(DataAccessResourceFailureException | TransactionException ex) {
            throw new OperationsUnavailableException("request report database unavailable, retry later");
        }
    }
    public RequestReadResult<RequestHourlyMetric> hourly(long caller, ScopePath scope, Instant from, Instant to, String component, String route) {
        return read(caller,scope,from,to,component,route,"hourly",1000,RequestHourlyMetric.class,queries::hourly);
    }
    public RequestReadResult<RequestErrorMetric> topErrors(long caller, ScopePath scope, Instant from, Instant to, String component, String route,int limit) {
        if(limit<1 || limit>100) throw new IllegalArgumentException("top errors limit must be between 1 and 100");
        return read(caller,scope,from,to,component,route,"top-errors",limit,RequestErrorMetric.class,q->queries.topErrors(q,limit));
    }
}

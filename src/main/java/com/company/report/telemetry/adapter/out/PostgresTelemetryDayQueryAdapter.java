package com.company.report.telemetry.adapter.out;

import com.company.report.shared.ScopePath;
import com.company.report.shared.Ratio;
import com.company.report.shared.adapter.out.ReportQueryTimeout;
import com.company.report.telemetry.application.port.TelemetryDayQueryPort;
import com.company.report.telemetry.domain.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import java.sql.Types;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.UUID;

public class PostgresTelemetryDayQueryAdapter implements TelemetryDayQueryPort {
    private final NamedParameterJdbcTemplate jdbc;
    private final java.util.function.Predicate<java.time.LocalDate> materialized;

    public PostgresTelemetryDayQueryAdapter(JdbcTemplate source, int timeoutSeconds) {
        this(source,timeoutSeconds,day->false);
    }
    public PostgresTelemetryDayQueryAdapter(JdbcTemplate source,int timeoutSeconds,
            java.util.function.Predicate<java.time.LocalDate> materialized) {
        this.materialized=materialized;
        if (timeoutSeconds < 1) throw new IllegalArgumentException("timeout must be positive");
        jdbc = ReportQueryTimeout.jdbc(source, timeoutSeconds);
    }

    private String selected(TelemetryDayQuery query) {
        String operator = query.scope().includeDescendants() ? "<@" : "=";
        if(materialized.test(query.day())) {
            return "WITH visible AS (SELECT *,telemetry_owner "+operator+" CAST(:scope AS ltree) allowed "
                +"FROM rpt.mv_telemetry_vehicle WHERE snapshot_date=CAST(:day AS date) AND owning_tenant_path "+operator+" CAST(:scope AS ltree)), "
                +"selected AS (SELECT vehicle_id,owning_tenant_path,vin,license_plate,"
                +"CASE WHEN allowed THEN telemetry_id END telemetry_id,CASE WHEN allowed THEN revision END revision,"
                +"CASE WHEN allowed THEN coalesce(data_status,'MISSING') ELSE 'MISSING' END data_status,"
                +java.util.stream.Stream.of("odo_end_km","soh_pct_last","cell_temp_max_c","silent_hours","job_run_id")
                    .map(c->"CASE WHEN allowed THEN "+c+" END "+c).collect(java.util.stream.Collectors.joining(","))
                +" FROM visible) ";
        }
        return """
                WITH latest AS (
                    SELECT DISTINCT ON (vehicle_id) vehicle_id, owning_tenant_path, revision, data_status,
                        odo_end_km, soh_pct_last, cell_temp_max_c, silent_hours, job_run_id
                    FROM rpt.telemetry_daily_snapshot WHERE snapshot_date = CAST(:day AS date)
                    ORDER BY vehicle_id, revision DESC
                ), selected AS (
                    SELECT v.vehicle_id, v.owning_tenant_path, v.vin, v.license_plate,
                        t.vehicle_id AS telemetry_id, t.revision, COALESCE(t.data_status,'MISSING') AS data_status,
                        t.odo_end_km, t.soh_pct_last, t.cell_temp_max_c, t.silent_hours, t.job_run_id
                    FROM rpt.vehicle_daily_snapshot v LEFT JOIN latest t ON t.vehicle_id = v.vehicle_id
                        AND t.owning_tenant_path %s CAST(:scope AS ltree)
                    WHERE v.snapshot_date = CAST(:day AS date) AND v.owning_tenant_path %s CAST(:scope AS ltree)
                )
                """.formatted(operator, operator);
    }

    @Override public TelemetryDayMetric daily(TelemetryDayQuery query) {
        String sql = selected(query) + """
                SELECT count(*) AS total, count(telemetry_id) AS reporting,
                    count(*) FILTER (WHERE telemetry_id IS NULL) AS silent,
                    count(*) FILTER (WHERE data_status = 'MISSING') AS missing,
                    round(avg(soh_pct_last)::numeric,2) AS soh,
                    count(*) FILTER (WHERE soh_pct_last < 80) AS soh_alerts,
                    count(*) FILTER (WHERE cell_temp_max_c > 55) AS temp_alerts FROM selected
                """;
        return ReportQueryTimeout.run(() -> jdbc.queryForObject(sql, params(query), (rs, i) -> {
            long total = rs.getLong("total"), reporting = rs.getLong("reporting");
            return new TelemetryDayMetric(query.day(), query.scope().path(), total, reporting,
                    rs.getLong("silent"), rs.getLong("missing"), Ratio.from(reporting, total).orElse(null),
                    number(rs,"soh"), rs.getLong("soh_alerts"), rs.getLong("temp_alerts"));
        }));
    }

    @Override public List<TelemetryVehicleItem> vehicles(TelemetryDayQuery query, TelemetryStatus status, Long afterVehicleId, int limit) {
        if (limit < 1 || limit > 201) throw new IllegalArgumentException("query limit must be 1..201");
        if (afterVehicleId != null && afterVehicleId < 1) throw new IllegalArgumentException("invalid vehicle position");
        String sql = selected(query) + "SELECT * FROM selected WHERE (:status IS NULL OR data_status = :status)"
                + " AND (:after IS NULL OR vehicle_id > :after) ORDER BY vehicle_id LIMIT :limit";
        var params = params(query).addValue("status", status == null ? null : status.name(), Types.VARCHAR)
                .addValue("after", afterVehicleId, Types.BIGINT).addValue("limit", limit);
        return ReportQueryTimeout.run(() -> jdbc.query(sql, params, (rs, i) -> new TelemetryVehicleItem(
                query.day(), rs.getLong("vehicle_id"), ScopePath.parse(rs.getString("owning_tenant_path")),
                rs.getString("vin"), rs.getString("license_plate"), rs.getObject("revision", Integer.class),
                TelemetryStatus.valueOf(rs.getString("data_status")), number(rs,"odo_end_km"),
                number(rs,"soh_pct_last"), number(rs,"cell_temp_max_c"),
                number(rs,"silent_hours"), rs.getObject("job_run_id", UUID.class))));
    }

    private static MapSqlParameterSource params(TelemetryDayQuery query) {
        return new MapSqlParameterSource().addValue("day", query.day()).addValue("scope", query.scope().path().toString());
    }

    private static Double number(ResultSet rs, String column) throws SQLException {
        var value = rs.getBigDecimal(column);
        return value == null ? null : value.doubleValue();
    }
}

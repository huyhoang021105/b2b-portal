package com.company.report.requestreport.adapter.out;

import com.company.report.requestreport.application.port.RequestReportQueryPort;
import com.company.report.requestreport.domain.*;
import com.company.report.shared.adapter.out.ReportQueryTimeout;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import java.sql.Timestamp;
import java.sql.Types;
import java.util.List;

/** Reads raw requests: the historical hourly rollup has no tenant in its grain. */
public class PostgresRequestReportQueryAdapter implements RequestReportQueryPort {
    private final NamedParameterJdbcTemplate jdbc;
    private static final String HOURLY = """
            SELECT date_trunc('hour', occurred_at AT TIME ZONE 'Asia/Ho_Chi_Minh')
                       AT TIME ZONE 'Asia/Ho_Chi_Minh' AS bucket_hour,
                component, route_template, count(*) AS total_requests,
                count(*) FILTER (WHERE outcome <> 'SUCCESS') AS error_count,
                round(100.0 * count(*) FILTER (WHERE outcome <> 'SUCCESS') / count(*), 2) AS error_rate_pct,
                count(*) FILTER (WHERE outcome = 'CLIENT_ERROR') AS client_error_4xx,
                count(*) FILTER (WHERE outcome = 'SERVER_ERROR') AS server_error_5xx,
                count(*) FILTER (WHERE outcome = 'TIMEOUT') AS timeout_count,
                percentile_cont(0.50) WITHIN GROUP (ORDER BY duration_ms) AS p50_duration_ms,
                percentile_cont(0.95) WITHIN GROUP (ORDER BY duration_ms) AS p95_duration_ms,
                percentile_cont(0.99) WITHIN GROUP (ORDER BY duration_ms) AS p99_duration_ms
            FROM scoped GROUP BY bucket_hour, component, route_template
            ORDER BY bucket_hour, component, route_template LIMIT :limit
            """;
    private static final String TOP_ERRORS = """
            , totals AS (
                SELECT component, route_template, count(*) AS total_requests
                FROM scoped GROUP BY component, route_template
            )
            SELECT s.component, s.route_template, s.error_category, s.error_code, count(*) AS error_count,
                t.total_requests, round(100.0 * count(*) / t.total_requests, 2) AS error_rate_pct,
                count(*) FILTER (WHERE s.outcome = 'CLIENT_ERROR') AS client_error_4xx,
                count(*) FILTER (WHERE s.outcome = 'SERVER_ERROR') AS server_error_5xx,
                count(*) FILTER (WHERE s.outcome = 'TIMEOUT') AS timeout_count
            FROM scoped s JOIN totals t USING (component, route_template)
            WHERE s.outcome <> 'SUCCESS'
            GROUP BY s.component, s.route_template, s.error_category, s.error_code, t.total_requests
            ORDER BY error_count DESC, s.component, s.route_template, s.error_category, s.error_code NULLS LAST
            LIMIT :limit
            """;

    public PostgresRequestReportQueryAdapter(JdbcTemplate source, int timeoutSeconds) {
        if (timeoutSeconds < 1) throw new IllegalArgumentException("query timeout must be positive");
        this.jdbc = ReportQueryTimeout.jdbc(source, timeoutSeconds);
    }

    private String scoped(RequestReportQuery query) {
        return """
                WITH scoped AS (
                    SELECT occurred_at, component, route_template, COALESCE(error_category, 'NONE') AS error_category,
                        error_code, outcome, duration_ms FROM ops.request_log
                    WHERE occurred_at >= :from AND occurred_at < :to AND tenant_path
                """ + (query.scope().includeDescendants() ? " <@ " : " = ") + """
                    CAST(:scope AS ltree) AND (:component IS NULL OR component = :component)
                    AND (:route IS NULL OR route_template = :route)
                )
                """;
    }

    private MapSqlParameterSource params(RequestReportQuery query, int limit) {
        if (limit < 1 || limit > 1001) throw new IllegalArgumentException("query row limit must be between 1 and 1001");
        return new MapSqlParameterSource().addValue("from", Timestamp.from(query.from())).addValue("to", Timestamp.from(query.to()))
                .addValue("scope", query.scope().path().toString()).addValue("component", query.component(), Types.VARCHAR)
                .addValue("route", query.route(), Types.VARCHAR).addValue("limit", limit);
    }

    @Override public List<RequestHourlyMetric> hourly(RequestReportQuery query, int limit) {
        return ReportQueryTimeout.run(() -> jdbc.query(scoped(query) + HOURLY, params(query, limit), (r, i) ->
                new RequestHourlyMetric(r.getTimestamp("bucket_hour").toInstant(), r.getString("component"), r.getString("route_template"),
                        r.getLong("total_requests"), r.getLong("error_count"), r.getBigDecimal("error_rate_pct"),
                        r.getLong("client_error_4xx"), r.getLong("server_error_5xx"), r.getLong("timeout_count"),
                        r.getObject("p50_duration_ms", Double.class), r.getObject("p95_duration_ms", Double.class), r.getObject("p99_duration_ms", Double.class))));
    }

    @Override public List<RequestErrorMetric> topErrors(RequestReportQuery query, int limit) {
        return ReportQueryTimeout.run(() -> jdbc.query(scoped(query) + TOP_ERRORS, params(query, limit), (r, i) ->
                new RequestErrorMetric(r.getString("component"), r.getString("route_template"), r.getString("error_category"), r.getString("error_code"),
                        r.getLong("error_count"), r.getLong("total_requests"), r.getBigDecimal("error_rate_pct"),
                        r.getLong("client_error_4xx"), r.getLong("server_error_5xx"), r.getLong("timeout_count"))));
    }
}

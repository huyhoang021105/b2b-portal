package com.company.report.errorcase.adapter.out;

import com.company.report.errorcase.application.port.RequestHourlyRollupRepositoryPort;
import com.company.report.errorcase.domain.RequestHourlyRollup;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

public class PostgresRequestHourlyRollupRepositoryAdapter implements RequestHourlyRollupRepositoryPort {

    private static final String SQL_ROLLUP = """
            INSERT INTO rpt.request_hourly_rollup (
                bucket_hour, component, route_template, error_category,
                total_requests, error_count, error_rate,
                client_error_4xx, server_error_5xx, timeout_count,
                p50_duration_ms, p95_duration_ms, p99_duration_ms, job_run_id, updated_at
            )
            SELECT
                date_trunc('hour', occurred_at) AS bucket_hour,
                component,
                route_template,
                COALESCE(error_category, 'NONE') AS error_category,
                COUNT(*) AS total_requests,
                COUNT(*) FILTER (WHERE outcome != 'SUCCESS') AS error_count,
                ROUND((COUNT(*) FILTER (WHERE outcome != 'SUCCESS') * 100.0) / NULLIF(COUNT(*), 0), 2) AS error_rate,
                COUNT(*) FILTER (WHERE outcome = 'CLIENT_ERROR') AS client_error_4xx,
                COUNT(*) FILTER (WHERE outcome = 'SERVER_ERROR') AS server_error_5xx,
                COUNT(*) FILTER (WHERE outcome = 'TIMEOUT') AS timeout_count,
                PERCENTILE_CONT(0.50) WITHIN GROUP (ORDER BY duration_ms)::INTEGER AS p50_duration_ms,
                PERCENTILE_CONT(0.95) WITHIN GROUP (ORDER BY duration_ms)::INTEGER AS p95_duration_ms,
                PERCENTILE_CONT(0.99) WITHIN GROUP (ORDER BY duration_ms)::INTEGER AS p99_duration_ms,
                ?::uuid AS job_run_id,
                now() AS updated_at
            FROM ops.request_log
            WHERE occurred_at >= ? AND occurred_at < ?
            GROUP BY date_trunc('hour', occurred_at), component, route_template, COALESCE(error_category, 'NONE')
            ON CONFLICT (bucket_hour, component, route_template, error_category)
            DO UPDATE SET
                total_requests   = EXCLUDED.total_requests,
                error_count      = EXCLUDED.error_count,
                error_rate       = EXCLUDED.error_rate,
                client_error_4xx = EXCLUDED.client_error_4xx,
                server_error_5xx = EXCLUDED.server_error_5xx,
                timeout_count    = EXCLUDED.timeout_count,
                p50_duration_ms  = EXCLUDED.p50_duration_ms,
                p95_duration_ms  = EXCLUDED.p95_duration_ms,
                p99_duration_ms  = EXCLUDED.p99_duration_ms,
                job_run_id       = EXCLUDED.job_run_id,
                updated_at       = now()
            """;

    private static final String SQL_SELECT_BY_HOUR = """
            SELECT bucket_hour, component, route_template, error_category,
                   total_requests, error_count, error_rate,
                   client_error_4xx, server_error_5xx, timeout_count,
                   p50_duration_ms, p95_duration_ms, p99_duration_ms
            FROM rpt.request_hourly_rollup
            WHERE bucket_hour = ?
            ORDER BY component, route_template, error_category
            """;

    private static final RowMapper<RequestHourlyRollup> ROW_MAPPER = (rs, rowNum) -> new RequestHourlyRollup(
            rs.getTimestamp("bucket_hour").toInstant(),
            rs.getString("component"),
            rs.getString("route_template"),
            rs.getString("error_category"),
            rs.getInt("total_requests"),
            rs.getInt("error_count"),
            rs.getBigDecimal("error_rate"),
            rs.getInt("client_error_4xx"),
            rs.getInt("server_error_5xx"),
            rs.getInt("timeout_count"),
            rs.getObject("p50_duration_ms", Integer.class),
            rs.getObject("p95_duration_ms", Integer.class),
            rs.getObject("p99_duration_ms", Integer.class)
    );

    private final JdbcTemplate jdbcTemplate;

    public PostgresRequestHourlyRollupRepositoryAdapter(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = Objects.requireNonNull(jdbcTemplate, "jdbcTemplate must not be null");
    }

    @Override
    @Transactional
    public int executeHourlyRollup(Instant startHour, Instant endHour, UUID jobRunId) {
        Objects.requireNonNull(jobRunId, "jobRunId must not be null");
        return jdbcTemplate.update(SQL_ROLLUP, jobRunId, Timestamp.from(startHour), Timestamp.from(endHour));
    }

    @Override
    public List<RequestHourlyRollup> findRollupsByHour(Instant bucketHour) {
        return jdbcTemplate.query(SQL_SELECT_BY_HOUR, ROW_MAPPER, Timestamp.from(bucketHour));
    }
}

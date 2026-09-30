package com.company.report.telemetry.adapter.out;

import com.company.report.shared.ScopePath;
import com.company.report.telemetry.application.port.TelemetrySnapshotRepositoryPort;
import com.company.report.telemetry.domain.TelemetryDailySnapshot;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Date;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

public class PostgresTelemetrySnapshotRepositoryAdapter implements TelemetrySnapshotRepositoryPort {

    private final JdbcTemplate jdbcTemplate;

    private static final RowMapper<TelemetryDailySnapshot> ROW_MAPPER = (rs, rowNum) -> {
        Date date = rs.getDate("snapshot_date");
        String path = rs.getString("owning_tenant_path");
        Double odo = rs.getObject("odo_end_km") != null ? rs.getDouble("odo_end_km") : null;
        Double soh = rs.getObject("soh_pct_last") != null ? rs.getDouble("soh_pct_last") : null;
        Double temp = rs.getObject("cell_temp_max_c") != null ? rs.getDouble("cell_temp_max_c") : null;
        Double silent = rs.getObject("silent_hours") != null ? rs.getDouble("silent_hours") : null;
        String jobRunIdStr = rs.getString("job_run_id");
        UUID jobRunId = jobRunIdStr != null ? UUID.fromString(jobRunIdStr) : null;

        return new TelemetryDailySnapshot(
                date.toLocalDate(),
                rs.getLong("vehicle_id"),
                rs.getInt("revision"),
                ScopePath.parse(path != null ? path : "vn"),
                odo,
                soh,
                temp,
                rs.getString("data_status"),
                silent,
                jobRunId
        );
    };

    public PostgresTelemetrySnapshotRepositoryAdapter(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = Objects.requireNonNull(jdbcTemplate, "jdbcTemplate must not be null");
    }

    @Override
    @Transactional
    public int executeSnapshot(LocalDate snapshotDate, UUID jobRunId) {
        Objects.requireNonNull(snapshotDate, "snapshotDate must not be null");
        UUID effectiveRunId = jobRunId != null ? jobRunId : UUID.randomUUID();
        long startTime = System.currentTimeMillis();

        // 1. Record RUNNING state in ops.job_run_log (Decision 006 §6)
        jdbcTemplate.update("""
                INSERT INTO ops.job_run_log (run_id, job_name, target_date, status, started_at)
                VALUES (?, 'telemetry_daily_snapshot', ?, 'RUNNING', now())
                ON CONFLICT (run_id) DO NOTHING
                """, effectiveRunId, Date.valueOf(snapshotDate));

        try {
            // 2. Aggregate telemetry.ping events from ops.ingest_event into rpt.telemetry_daily_snapshot
            String sql = """
                    INSERT INTO rpt.telemetry_daily_snapshot (
                        snapshot_date, vehicle_id, revision, owning_tenant_path,
                        odo_end_km, soh_pct_last, cell_temp_max_c, data_status, silent_hours, job_run_id
                    )
                    SELECT
                        CAST(? AS date) AS snapshot_date,
                        (payload->>'vehicle_id')::bigint AS vehicle_id,
                        COALESCE((payload->>'revision')::integer, 1) AS revision,
                        tenant_path AS owning_tenant_path,
                        (payload->>'odometer')::numeric(10, 2) AS odo_end_km,
                        (payload->>'soh')::numeric(5, 2) AS soh_pct_last,
                        (payload->>'cell_temp_max')::numeric(5, 2) AS cell_temp_max_c,
                        COALESCE(payload->>'data_status', 'COMPLETE') AS data_status,
                        ROUND(EXTRACT(EPOCH FROM ((CAST(? AS date) + 1)::timestamp AT TIME ZONE 'Asia/Ho_Chi_Minh' - MAX(occurred_at))) / 3600.0, 1) AS silent_hours,
                        ? AS job_run_id
                    FROM ops.ingest_event
                    WHERE event_type = 'telemetry.ping'
                      AND occurred_at >= (CAST(? AS date)::timestamp AT TIME ZONE 'Asia/Ho_Chi_Minh')
                      AND occurred_at < ((CAST(? AS date) + 1)::timestamp AT TIME ZONE 'Asia/Ho_Chi_Minh')
                    GROUP BY (payload->>'vehicle_id')::bigint,
                             COALESCE((payload->>'revision')::integer, 1),
                             tenant_path,
                             (payload->>'odometer')::numeric(10, 2),
                             (payload->>'soh')::numeric(5, 2),
                             (payload->>'cell_temp_max')::numeric(5, 2),
                             COALESCE(payload->>'data_status', 'COMPLETE')
                    ON CONFLICT (snapshot_date, vehicle_id, revision)
                    DO UPDATE SET
                        owning_tenant_path = EXCLUDED.owning_tenant_path,
                        odo_end_km = EXCLUDED.odo_end_km,
                        soh_pct_last = EXCLUDED.soh_pct_last,
                        cell_temp_max_c = EXCLUDED.cell_temp_max_c,
                        data_status = EXCLUDED.data_status,
                        silent_hours = EXCLUDED.silent_hours,
                        job_run_id = EXCLUDED.job_run_id
                    """;

            Date sqlDate = Date.valueOf(snapshotDate);
            int count = jdbcTemplate.update(sql, sqlDate, sqlDate, effectiveRunId, sqlDate, sqlDate);
            long elapsed = System.currentTimeMillis() - startTime;

            // 3. Mark SUCCESS in ops.job_run_log
            jdbcTemplate.update("""
                    UPDATE ops.job_run_log
                    SET status = 'SUCCESS',
                        finished_at = now(),
                        duration_ms = ?,
                        records_processed = ?
                    WHERE run_id = ?
                    """, elapsed, count, effectiveRunId);

            return count;
        } catch (Exception ex) {
            long elapsed = System.currentTimeMillis() - startTime;
            String safeError = ex.getMessage() != null ? ex.getMessage().substring(0, Math.min(ex.getMessage().length(), 250)) : "Unknown error";
            jdbcTemplate.update("""
                    UPDATE ops.job_run_log
                    SET status = 'FAILED',
                        finished_at = now(),
                        duration_ms = ?,
                        error_message = ?
                    WHERE run_id = ?
                    """, elapsed, safeError, effectiveRunId);
            throw ex;
        }
    }

    @Override
    public List<TelemetryDailySnapshot> findByDate(LocalDate snapshotDate) {
        String sql = """
                SELECT snapshot_date, vehicle_id, revision, owning_tenant_path::text,
                       odo_end_km, soh_pct_last, cell_temp_max_c, data_status, silent_hours, job_run_id
                FROM rpt.telemetry_daily_snapshot
                WHERE snapshot_date = ?
                ORDER BY vehicle_id, revision
                """;
        return jdbcTemplate.query(sql, ROW_MAPPER, Date.valueOf(snapshotDate));
    }
}

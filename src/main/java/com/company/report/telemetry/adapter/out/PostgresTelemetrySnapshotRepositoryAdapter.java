package com.company.report.telemetry.adapter.out;

import com.company.report.shared.ScopePath;
import com.company.report.shared.adapter.out.PostgresDatasetRevisionWriter;
import com.company.report.telemetry.application.usecase.BuildTelemetryDailySnapshotService;
import com.company.report.telemetry.application.port.TelemetrySnapshotRepositoryPort;
import com.company.report.telemetry.domain.TelemetryDailySnapshot;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.sql.Date;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

public class PostgresTelemetrySnapshotRepositoryAdapter implements TelemetrySnapshotRepositoryPort {

    private final JdbcTemplate jdbcTemplate;
    private final TransactionTemplate transaction;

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
        this.transaction = new TransactionTemplate(new DataSourceTransactionManager(jdbcTemplate.getDataSource()));
    }

    @Override
    public int executeSnapshot(LocalDate snapshotDate, UUID jobRunId) {
        Objects.requireNonNull(snapshotDate, "snapshotDate must not be null");
        UUID run = jobRunId != null ? jobRunId : UUID.randomUUID();
        return Objects.requireNonNull(transaction.execute(status -> {
            // Acquire before reading: a waiting writer gets a fresh READ COMMITTED view.
            jdbcTemplate.queryForObject("SELECT pg_advisory_xact_lock(7421, ?)",
                    (rs, n) -> 0, Math.toIntExact(snapshotDate.toEpochDay()));
            int written = jdbcTemplate.queryForObject("""
                WITH source AS MATERIALIZED (
                    SELECT *, (payload->>'vehicle_id')::bigint AS vehicle_id
                    FROM ops.ingest_event
                    WHERE event_type = 'telemetry.ping'
                      AND occurred_at >= (?::date::timestamp AT TIME ZONE 'Asia/Ho_Chi_Minh')
                      AND occurred_at < ((?::date + 1)::timestamp AT TIME ZONE 'Asia/Ho_Chi_Minh')
                ), selected AS (
                    SELECT DISTINCT ON (vehicle_id) vehicle_id, event_id, tenant_path,
                        (payload->>'odometer')::numeric(10,2) AS odo,
                        (payload->>'soh')::numeric(5,2) AS soh,
                        (payload->>'cell_temp_max')::numeric(5,2) AS temp,
                        COALESCE(payload->>'data_status','COMPLETE') AS data_status,
                        round(EXTRACT(EPOCH FROM ((?::date + 1)::timestamp AT TIME ZONE
                            'Asia/Ho_Chi_Minh' - occurred_at)) / 3600.0, 1) AS silent
                    FROM source ORDER BY vehicle_id, occurred_at DESC, created_at DESC, event_id DESC
                ), latest AS (
                    SELECT DISTINCT ON (vehicle_id) * FROM rpt.telemetry_daily_snapshot
                    WHERE snapshot_date = ? ORDER BY vehicle_id, revision DESC
                ), inserted AS (
                    INSERT INTO rpt.telemetry_daily_snapshot(snapshot_date,vehicle_id,revision,
                        owning_tenant_path,odo_end_km,soh_pct_last,cell_temp_max_c,data_status,silent_hours,job_run_id)
                    SELECT ?, s.vehicle_id, COALESCE(l.revision,0)+1, s.tenant_path,
                        s.odo,s.soh,s.temp,s.data_status,s.silent, ?
                    FROM selected s LEFT JOIN latest l USING(vehicle_id)
                    WHERE l.vehicle_id IS NULL OR
                        ROW(s.tenant_path,s.odo,s.soh,s.temp,s.data_status,s.silent) IS DISTINCT FROM
                        ROW(l.owning_tenant_path,l.odo_end_km,l.soh_pct_last,l.cell_temp_max_c,l.data_status,l.silent_hours)
                    RETURNING vehicle_id,revision
                ), context AS (
                    SELECT jsonb_build_object('reason', CASE WHEN EXISTS(SELECT 1 FROM source
                        WHERE (created_at AT TIME ZONE 'Asia/Ho_Chi_Minh')::date > ?)
                        THEN 'late_telemetry' ELSE 'telemetry_snapshot' END, 'date', ?::text,
                        'source_events', COALESCE((SELECT jsonb_agg(event_id ORDER BY event_id) FROM source),'[]'::jsonb),
                        'revisions', COALESCE((SELECT jsonb_agg(jsonb_build_object('vehicle_id',s.vehicle_id,
                            'event_id',s.event_id,'revision',COALESCE(i.revision,l.revision)))
                            FROM selected s LEFT JOIN inserted i USING(vehicle_id)
                            LEFT JOIN latest l USING(vehicle_id)), '[]'::jsonb)) AS metadata
                ), logged AS (
                    UPDATE ops.job_run_log SET metadata = COALESCE(ops.job_run_log.metadata,'{}'::jsonb) || context.metadata
                    FROM context WHERE run_id = ? RETURNING run_id
                ) SELECT count(*) FROM inserted
                """, Integer.class, snapshotDate, snapshotDate, snapshotDate, snapshotDate,
                    snapshotDate, run, snapshotDate, snapshotDate.toString(), run);
            new PostgresDatasetRevisionWriter(jdbcTemplate).bump(BuildTelemetryDailySnapshotService.JOB_NAME, snapshotDate);
            return written;
        }));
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

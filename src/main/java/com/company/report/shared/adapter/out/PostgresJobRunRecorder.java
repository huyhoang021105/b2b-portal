package com.company.report.shared.adapter.out;

import com.company.report.shared.application.port.JobRunRecorder;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

import java.time.LocalDate;
import java.util.Objects;
import java.util.UUID;

/**
 * {@link JobRunRecorder} on {@code ops.job_run_log}. No @Transactional: every statement
 * auto-commits, so the log row survives even when the job's own work rolls back.
 */
public class PostgresJobRunRecorder implements JobRunRecorder {

    private static final String START_SQL = """
            INSERT INTO ops.job_run_log (job_name, target_date, status)
            VALUES (:jobName, :targetDate, 'RUNNING')
            RETURNING run_id
            """;

    // clock_timestamp(), not now(): now() is the transaction start, which would make
    // duration_ms 0 if a caller ever wraps start..finish in one transaction.
    // "AND status = 'RUNNING'" makes a second finish a no-op that finish() reports as an error.
    private static final String FINISH_SQL = """
            UPDATE ops.job_run_log
            SET status            = :status,
                finished_at       = clock_timestamp(),
                duration_ms       = CAST(EXTRACT(EPOCH FROM (clock_timestamp() - started_at)) * 1000 AS bigint),
                records_processed = :records,
                error_message     = :errorMessage
            WHERE run_id = :runId
              AND status = 'RUNNING'
            """;

    private final NamedParameterJdbcTemplate jdbc;

    public PostgresJobRunRecorder(JdbcTemplate jdbcTemplate) {
        this.jdbc = new NamedParameterJdbcTemplate(jdbcTemplate);
    }

    @Override
    public UUID start(String jobName, LocalDate targetDate) {
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("jobName", Objects.requireNonNull(jobName, "jobName"))
                .addValue("targetDate", Objects.requireNonNull(targetDate, "targetDate"));
        return jdbc.queryForObject(START_SQL, params, UUID.class);
    }

    @Override
    public void succeed(UUID runId, int recordsProcessed) {
        finish(runId, "SUCCESS", recordsProcessed, null);
    }

    @Override
    public void fail(UUID runId, String errorMessage) {
        finish(runId, "FAILED", 0, errorMessage);
    }

    private void finish(UUID runId, String status, int records, String errorMessage) {
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("runId", Objects.requireNonNull(runId, "runId"))
                .addValue("status", status)
                .addValue("records", records)
                .addValue("errorMessage", errorMessage);
        if (jdbc.update(FINISH_SQL, params) != 1) {
            throw new IllegalStateException("job run " + runId + " is not RUNNING, cannot mark it " + status);
        }
    }
}

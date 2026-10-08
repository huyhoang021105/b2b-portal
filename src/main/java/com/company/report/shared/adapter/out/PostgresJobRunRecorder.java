package com.company.report.shared.adapter.out;

import com.company.report.shared.application.port.JobRunRecorder;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

import java.time.LocalDate;
import java.util.Objects;
import java.util.UUID;

/**
 * Each call commits in REQUIRES_NEW so a failed data transaction retains its audit.
 */
public class PostgresJobRunRecorder implements JobRunRecorder {

    private static final ThreadLocal<java.util.Map<String,Object>> CONTEXT = ThreadLocal.withInitial(java.util.Map::of);
    public static <T> T withContext(java.util.Map<String,Object> context, java.util.function.Supplier<T> work) {
        var prior = CONTEXT.get(); CONTEXT.set(context);
        try { return work.get(); } finally { CONTEXT.set(prior); }
    }

    private static final String START_SQL = """
            INSERT INTO ops.job_run_log (job_name, target_date, status, metadata)
            VALUES (:jobName, :targetDate, 'RUNNING', :metadata::jsonb)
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
    private final org.springframework.transaction.support.TransactionTemplate transaction;
    private final com.fasterxml.jackson.databind.ObjectMapper json = new com.fasterxml.jackson.databind.ObjectMapper();

    public PostgresJobRunRecorder(JdbcTemplate jdbcTemplate) {
        this.jdbc = new NamedParameterJdbcTemplate(jdbcTemplate);
        transaction = new org.springframework.transaction.support.TransactionTemplate(
                new org.springframework.jdbc.datasource.DataSourceTransactionManager(jdbcTemplate.getDataSource()));
        transaction.setPropagationBehavior(org.springframework.transaction.TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    @Override
    public UUID start(String jobName, LocalDate targetDate) {
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("jobName", Objects.requireNonNull(jobName, "jobName"))
                .addValue("targetDate", Objects.requireNonNull(targetDate, "targetDate"));
        try { params.addValue("metadata", json.writeValueAsString(CONTEXT.get())); }
        catch (com.fasterxml.jackson.core.JsonProcessingException ex) { throw new IllegalStateException("Invalid run context",ex); }
        return transaction.execute(status -> jdbc.queryForObject(START_SQL, params, UUID.class));
    }

    @Override public void metadata(UUID runId, java.util.Map<String,Object> context) {
        final String encoded;
        try { encoded = json.writeValueAsString(context); }
        catch (com.fasterxml.jackson.core.JsonProcessingException ex) { throw new IllegalArgumentException("Invalid job metadata",ex); }
        transaction.executeWithoutResult(status -> {
            if (jdbc.update("UPDATE ops.job_run_log SET metadata = COALESCE(metadata,'{}'::jsonb) || :context::jsonb WHERE run_id = :run",
                    new MapSqlParameterSource().addValue("context",encoded).addValue("run",runId)) != 1)
                throw new IllegalStateException("Unknown job run");
        });
    }

    @Override
    public void succeed(UUID runId, int recordsProcessed) {
        if (org.springframework.transaction.support.TransactionSynchronizationManager.isActualTransactionActive()) {
            org.springframework.transaction.support.TransactionSynchronizationManager.registerSynchronization(
                new org.springframework.transaction.support.TransactionSynchronization() {
                    @Override public void afterCommit() { finish(runId,"SUCCESS",recordsProcessed,null); }
                    @Override public void afterCompletion(int state) {
                        if (state != STATUS_COMMITTED) finish(runId,"FAILED",0,"data transaction rolled back");
                    }
                });
        } else finish(runId, "SUCCESS", recordsProcessed, null);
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
        if (transaction.execute(tx -> jdbc.update(FINISH_SQL, params)) != 1) {
            throw new IllegalStateException("job run " + runId + " is not RUNNING, cannot mark it " + status);
        }
    }
}

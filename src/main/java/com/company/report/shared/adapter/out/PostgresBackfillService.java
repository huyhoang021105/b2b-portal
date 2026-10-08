package com.company.report.shared.adapter.out;

import com.company.report.shared.application.*;
import com.company.report.shared.application.port.*;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import net.javacrumbs.shedlock.core.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.time.*;
import java.util.*;
import java.util.function.ToIntFunction;

/** Durable command/checkpoints use the existing job ledger; no migration or changes to report grains. */
public final class PostgresBackfillService implements BackfillUseCase {
    public record Work(String name, ToIntFunction<LocalDate> action) {}
    private final JdbcTemplate jdbc;
    private final JobRunRecorder recorder;
    private final LockProvider locks;
    private final Duration maximum, minimum;
    private final Map<String,List<Work>> jobs;
    private final TransactionTemplate transaction;
    private final ObjectMapper json = new ObjectMapper();
    public PostgresBackfillService(JdbcTemplate jdbc, JobRunRecorder recorder, LockProvider locks,
            Duration maximum, Duration minimum, Map<String,List<Work>> jobs) {
        if (maximum.toMillis() < 100 || minimum.isNegative() || minimum.compareTo(maximum) > 0)
            throw new IllegalArgumentException("invalid backfill lease");
        this.jdbc=jdbc; this.recorder=recorder; this.locks=locks; this.maximum=maximum; this.minimum=minimum;
        this.jobs=Map.copyOf(jobs);
        transaction = new TransactionTemplate(new DataSourceTransactionManager(jdbc.getDataSource()));
    }
    @Override public Result execute(Command c) {
        if (!jobs.containsKey(c.job()) || c.from()==null || c.to()==null || c.from().isAfter(c.to())
                || c.to().toEpochDay()-c.from().toEpochDay() >= 30 || c.key()==null
                || !c.key().matches("[A-Za-z0-9_.:-]{1,128}") || c.actor()==null || c.actor().isBlank())
            throw new IllegalArgumentException("job, range (1..30 days), actor and Idempotency-Key are required");
        String key = digest(c.actor()+":"+c.key());
        var prior = operation(key,c);
        if (prior != null && prior.get("status").equals("SUCCESS")) return result(prior,c);
        SimpleLock lock = locks.lock(new LockConfiguration(Instant.now(),ShedLockedReportPipeline.LOCK_NAME,maximum,minimum))
                .orElseThrow(PipelineBusyException::new);
        long deadline = System.nanoTime()+maximum.dividedBy(2).toNanos();
        UUID operation = null;
        try {
            prior = operation(key,c);
            if (prior != null && prior.get("status").equals("SUCCESS")) return result(prior,c);
            LocalDate expanded = prior == null ? expandedTo(c) : LocalDate.parse(context(prior).get("expanded_to").toString());
            preconditions(c,expanded);
            if (prior == null) {
                operation = recorder.start("backfill_operation",c.to());
                recorder.metadata(operation,Map.of("key",key,"actor",c.actor(),"job",c.job(),"from",c.from().toString(),
                        "to",c.to().toString(),"expanded_to",expanded.toString(),"request_id",c.key(),"trace_id",Objects.toString(c.traceId(),"")));
            } else {
                operation = (UUID) prior.get("run_id");
                jdbc.update("UPDATE ops.job_run_log SET status='RUNNING',finished_at=NULL,error_message=NULL WHERE run_id=?",operation);
            }
            for (LocalDate day=c.from(); !day.isAfter(expanded); day=day.plusDays(1)) {
                for (Work work:jobs.get(c.job())) {
                    var saved = checkpoint(operation,work.name(),day);
                    if (saved != null && saved.get("status").equals("SUCCESS")) { recoverDataRuns(saved,true); continue; }
                    if (saved != null) { recoverDataRuns(saved,false); jdbc.update("UPDATE ops.job_run_log SET status='FAILED',error_message='recovery: prior writer exited' WHERE run_id=? AND status='RUNNING'",saved.get("run_id")); }
                    long remaining = (deadline-System.nanoTime())/1_000_000;
                    if (remaining < 50) throw new OperationsUnavailableException("backfill budget exhausted; resume with the same key");
                    UUID step = recorder.start("backfill_step",day);
                    recorder.metadata(step,Map.of("operation_id",operation.toString(),"step",work.name(),"date",day.toString(),"trace_id",Objects.toString(c.traceId(),"")));
                    LocalDate target=day;
                    UUID operationId=operation;
                    try {
                        transaction.setTimeout(Math.max(1,Math.toIntExact(remaining/1000)));
                        transaction.executeWithoutResult(tx -> {
                            jdbc.queryForObject("SELECT set_config('statement_timeout',?,true)",String.class,remaining+"ms");
                            int rows=PostgresJobRunRecorder.withContext(Map.of("operation_id",operationId.toString(),"checkpoint_id",step.toString()),() -> work.action().applyAsInt(target));
                            var ids=jdbc.queryForList("SELECT run_id FROM ops.job_run_log WHERE job_name=? AND target_date=? AND metadata->>'checkpoint_id'=?",UUID.class,work.name(),target,step.toString());
                            jdbc.update("UPDATE ops.job_run_log SET status='SUCCESS',finished_at=clock_timestamp(),duration_ms=(EXTRACT(EPOCH FROM (clock_timestamp()-started_at))*1000)::bigint,records_processed=?, "
                                    +"metadata=metadata || jsonb_build_object('data_run_ids',?::jsonb) WHERE run_id=?",rows,encode(ids),step);
                        });
                    } catch (RuntimeException ex) {
                        recorder.fail(step,"backfill step failed");
                        throw new OperationsUnavailableException("backfill step failed; resume with the same key");
                    }
                }
            }
            recorder.succeed(operation,steps(operation).size());
            return new Result(operation,"SUCCESS",c.from(),c.to(),expanded,steps(operation));
        } catch (RuntimeException ex) {
            if (operation != null) { try { recorder.fail(operation,"backfill interrupted; resume with the same key"); } catch (RuntimeException failure) { ex.addSuppressed(failure); } }
            throw ex;
        } finally { lock.unlock(); }
    }
    private Map<String,Object> operation(String key,Command c) {
        var found=jdbc.queryForList("SELECT * FROM ops.job_run_log WHERE job_name='backfill_operation' AND metadata->>'key'=? ORDER BY started_at LIMIT 1",key);
        if (found.isEmpty()) return null;
        var row=found.get(0); var m=context(row);
        if (!c.job().equals(m.get("job")) || !c.from().toString().equals(m.get("from")) || !c.to().toString().equals(m.get("to")))
            throw new PipelineBusyException("Idempotency-Key already belongs to a different command");
        return row;
    }
    private LocalDate expandedTo(Command c) {
        if (!c.job().equals("pipeline")) return c.to();
        var latest=jdbc.queryForObject("SELECT max(target_date) FROM ops.job_run_log WHERE job_name='fleet_vehicle_snapshot' AND status='SUCCESS'",LocalDate.class);
        LocalDate end=latest!=null && latest.isAfter(c.to()) ? latest:c.to();
        if (end.toEpochDay()-c.from().toEpochDay() >= 30)
            throw new IllegalArgumentException("expanded range "+c.from()+".."+end+" exceeds 30 days; split into chunks");
        return end;
    }
    private void preconditions(Command c,LocalDate end) {
        if (c.job().equals("requests")) return; // Independent raw request branch; no fleet/D-1 dependency.
        if (c.job().equals("pipeline")) {
            var previous=jdbc.queryForObject("SELECT max(target_date) FROM ops.job_run_log WHERE job_name='fleet_vehicle_snapshot' AND status='SUCCESS' AND target_date < ?",LocalDate.class,c.from());
            if (previous!=null && !previous.equals(c.from().minusDays(1)))
                throw new IllegalArgumentException("missing D-1 snapshot "+c.from().minusDays(1)+"; expand from first missing day");
        } else {
            for (LocalDate day=c.from(); !day.isAfter(end); day=day.plusDays(1)) {
                Boolean built=jdbc.queryForObject("SELECT EXISTS(SELECT 1 FROM ops.job_run_log WHERE job_name='fleet_vehicle_snapshot' AND target_date=? AND status='SUCCESS') OR EXISTS(SELECT 1 FROM rpt.vehicle_daily_snapshot s JOIN ops.job_run_log l ON l.run_id=s.job_run_id AND l.status='SUCCESS' WHERE s.snapshot_date=?)",Boolean.class,day,day);
                if (!Boolean.TRUE.equals(built)) throw new IllegalArgumentException("missing fleet snapshot for "+day);
            }
        }
    }
    private Map<String,Object> checkpoint(UUID operation,String name,LocalDate day) {
        var rows=jdbc.queryForList("SELECT * FROM ops.job_run_log WHERE job_name='backfill_step' AND target_date=? AND metadata->>'operation_id'=? AND metadata->>'step'=? ORDER BY started_at DESC LIMIT 1",day,operation.toString(),name);
        return rows.isEmpty()?null:rows.get(0);
    }
    private void recoverDataRuns(Map<String,Object> checkpoint,boolean committed) {
        // The shared session guard proves the former writer has exited before recovery can enter.
        jdbc.update("UPDATE ops.job_run_log SET status=?,finished_at=clock_timestamp(),duration_ms=(EXTRACT(EPOCH FROM (clock_timestamp()-started_at))*1000)::bigint,records_processed=?,error_message=? WHERE status='RUNNING' AND metadata->>'checkpoint_id'=?",
                committed?"SUCCESS":"FAILED",committed?checkpoint.get("records_processed"):0,committed?null:"recovery: uncommitted step",checkpoint.get("run_id").toString());
    }
    private Result result(Map<String,Object> operation,Command c) {
        var id=(UUID)operation.get("run_id");
        return new Result(id,"SUCCESS",c.from(),c.to(),LocalDate.parse(context(operation).get("expanded_to").toString()),steps(id));
    }
    private List<Step> steps(UUID operation) {
        return jdbc.queryForList("SELECT * FROM ops.job_run_log WHERE job_name='backfill_step' AND status='SUCCESS' AND metadata->>'operation_id'=? ORDER BY target_date,started_at",operation.toString()).stream().map(row -> {
            var m=context(row);
            var ids=((List<?>)m.getOrDefault("data_run_ids",List.of())).stream().map(id -> UUID.fromString(id.toString())).toList();
            return new Step((UUID)row.get("run_id"),m.get("step").toString(),((java.sql.Date)row.get("target_date")).toLocalDate(),ids);
        }).toList();
    }
    private Map<String,Object> context(Map<String,Object> row) {
        try { return json.readValue(row.get("metadata").toString(),new TypeReference<Map<String,Object>>(){}); }
        catch (java.io.IOException ex) { throw new IllegalStateException("invalid operation metadata",ex); }
    }
    private String encode(Object value) {
        try { return json.writeValueAsString(value); }
        catch (java.io.IOException ex) { throw new IllegalStateException("invalid checkpoint",ex); }
    }
    private static String digest(String value) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8))); }
        catch (NoSuchAlgorithmException ex) { throw new IllegalStateException(ex); }
    }
}

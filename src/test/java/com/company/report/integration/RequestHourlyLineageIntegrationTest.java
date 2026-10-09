package com.company.report.integration;

import com.company.report.errorcase.application.usecase.RequestHourlyRollupService;
import com.company.report.shared.adapter.in.ReportPipelineScheduler;
import com.company.report.shared.adapter.out.ShedLockedReportPipeline;
import com.company.report.shared.application.*;
import com.company.report.shared.application.port.*;
import net.javacrumbs.shedlock.core.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.test.context.*;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.*;
import java.time.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Testcontainers
@AutoConfigureMockMvc
@SpringBootTest(properties = {"jobs.replay.enabled=true", "jobs.scheduler.enabled=false",
        "jobs.lock.maximum=PT10S", "jobs.lock.minimum=PT0S",
        "operations.backfill-token=request-backfill-test", "operations.error-case-token=request-error-test"})
class RequestHourlyLineageIntegrationTest {
    @Container static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:15-alpine")
            .withDatabaseName("request_lineage").withUsername("b2b_portal").withPassword("test")
            .withNetworkMode(System.getenv().getOrDefault("W4_TEST_NETWORK", "bridge"));
    @DynamicPropertySource static void database(DynamicPropertyRegistry properties) {
        properties.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        properties.add("spring.datasource.username", POSTGRES::getUsername);
        properties.add("spring.datasource.password", POSTGRES::getPassword);
    }
    @Autowired JdbcTemplate jdbc;
    @Autowired BackfillUseCase backfill;
    @Autowired ReportPipeline pipeline;
    @Autowired LockProvider locks;
    @Autowired RequestHourlyRollupService requests;
    @Autowired MockMvc api;
    private final LocalDate day = LocalDate.of(2026,9,22);
    private final ZoneId zone = ZoneId.of("Asia/Ho_Chi_Minh");
    @BeforeEach void clear() {
        // Keep ShedLock rows: its provider caches existing names across this Spring context.
        jdbc.execute("TRUNCATE ops.request_log,ops.job_run_log,rpt.request_hourly_rollup,"
                + "rpt.vehicle_daily_snapshot,rpt.fleet_daily_rollup,rpt.telemetry_daily_snapshot,"
                + "rpt.telemetry_daily_rollup,rpt.org_daily_snapshot,rpt.user_daily_snapshot CASCADE");
    }
    private void raw(Instant time,int latency) {
        jdbc.update("""
                INSERT INTO ops.request_log(occurred_at,country_code,tenant_path,request_id,http_method,
                    route_template,http_status,duration_ms,outcome,component)
                VALUES (?::timestamptz,'vn','vn',?,'GET','/lineage',200,?,'SUCCESS','lineage-test')
                """,time.toString(),UUID.randomUUID(),latency);
    }
    private BackfillUseCase.Command command(String key) {
        return new BackfillUseCase.Command("requests",day,day.plusDays(1),key,"backfill-operator","lineage-trace");
    }
    private List<Map<String,Object>> rows(LocalDate target) {
        return jdbc.queryForList("SELECT * FROM rpt.request_hourly_rollup WHERE bucket_hour >= ?::timestamptz "
                + "AND bucket_hour < ?::timestamptz ORDER BY bucket_hour",target.atStartOfDay(zone).toInstant().toString(),
                target.plusDays(1).atStartOfDay(zone).toInstant().toString());
    }
    private List<String> business() {
        return jdbc.queryForList("SELECT (to_jsonb(r)-ARRAY['id','job_run_id','created_at','updated_at'])::text "
                + "FROM rpt.request_hourly_rollup r ORDER BY bucket_hour",String.class);
    }
    private void assertLineage() {
        assertEquals(0,jdbc.queryForObject("""
                SELECT count(*) FROM rpt.request_hourly_rollup r LEFT JOIN ops.job_run_log l ON l.run_id=r.job_run_id
                WHERE l.status IS DISTINCT FROM 'SUCCESS' OR l.job_name <> 'request_hourly_rollup'
                    OR l.target_date <> (r.bucket_hour AT TIME ZONE 'Asia/Ho_Chi_Minh')::date
                """,Integer.class));
        assertEquals(0,jdbc.queryForObject("SELECT count(*) FROM ops.job_run_log WHERE status='RUNNING'",Integer.class));
    }
    @Test void threeBackfillsKeepMetricsAndWriteSuccessfulLineageAtHcmDayBoundaries() {
        Instant start=day.atStartOfDay(zone).toInstant(),end=day.plusDays(2).atStartOfDay(zone).toInstant();
        raw(start.minusSeconds(1),999); raw(start,10); raw(start.plusSeconds(1),30);
        raw(end.minusSeconds(1),50); raw(end,999);
        var first=backfill.execute(command("first"));
        assertEquals(2,first.steps().size()); assertEquals(first,backfill.execute(command("first")));
        var expected=business(); var original=rows(day);
        assertEquals(2,original.get(0).get("total_requests")); assertEquals(20,original.get(0).get("p50_duration_ms"));
        assertEquals(29,original.get(0).get("p95_duration_ms")); assertEquals(30,original.get(0).get("p99_duration_ms"));
        assertEquals(1,rows(day.plusDays(1)).get(0).get("total_requests"));
        for (String key:List.of("second","third")) { backfill.execute(command(key)); assertEquals(expected,business()); assertLineage(); }
        assertNotEquals(original.get(0).get("job_run_id"),rows(day).get(0).get("job_run_id"));
        assertEquals(6,jdbc.queryForObject("SELECT count(*) FROM ops.job_run_log WHERE job_name='request_hourly_rollup' AND status='SUCCESS'",Integer.class));
        assertEquals(0,jdbc.queryForObject("SELECT count(*) FROM rpt.vehicle_daily_snapshot",Integer.class));
        assertEquals(5,jdbc.queryForObject("SELECT count(*) FROM ops.request_log",Integer.class));
        UUID run=first.steps().get(0).dataRunIds().get(0);
        assertEquals("2026-09-21T17:00:00Z",jdbc.queryForObject("SELECT metadata->>'from' FROM ops.job_run_log WHERE run_id=?",String.class,run));
        assertEquals(first.operationId().toString(),jdbc.queryForObject("SELECT metadata->>'operation_id' FROM ops.job_run_log WHERE run_id=?",String.class,run));
        assertThrows(PipelineBusyException.class,() -> backfill.execute(new BackfillUseCase.Command("requests",day,day,"first","backfill-operator","trace")));
    }
    @Test void failedDayRollsBackOldLineageAndSameKeyResumesOnlyUncommittedStep() {
        raw(day.atStartOfDay(zone).toInstant(),10); raw(day.plusDays(1).atStartOfDay(zone).toInstant(),20);
        backfill.execute(command("baseline")); var previous=rows(day.plusDays(1));
        raw(day.plusDays(1).atStartOfDay(zone).toInstant().plusSeconds(1),90);
        jdbc.execute("CREATE FUNCTION ops.fail_request_day() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN "
                + "IF (NEW.bucket_hour AT TIME ZONE 'Asia/Ho_Chi_Minh')::date='2026-09-23' THEN RAISE EXCEPTION 'request fixture failure'; END IF; RETURN NEW; END $$");
        jdbc.execute("CREATE TRIGGER fail_request_day BEFORE INSERT OR UPDATE ON rpt.request_hourly_rollup FOR EACH ROW EXECUTE FUNCTION ops.fail_request_day()");
        try { assertThrows(OperationsUnavailableException.class,() -> backfill.execute(command("resume"))); }
        finally { jdbc.execute("DROP TRIGGER fail_request_day ON rpt.request_hourly_rollup"); jdbc.execute("DROP FUNCTION ops.fail_request_day()"); }
        assertEquals(previous,rows(day.plusDays(1))); var committed=rows(day);
        UUID operation=jdbc.queryForObject("SELECT run_id FROM ops.job_run_log WHERE job_name='backfill_operation' AND metadata->>'request_id'='resume'",UUID.class);
        assertEquals("FAILED",jdbc.queryForObject("SELECT status FROM ops.job_run_log WHERE run_id=?",String.class,operation));
        assertEquals(1,jdbc.queryForObject("SELECT count(*) FROM ops.job_run_log WHERE job_name='request_hourly_rollup' AND status='FAILED' AND records_processed=0",Integer.class));
        var resumed=backfill.execute(command("resume"));
        assertEquals(operation,resumed.operationId()); assertEquals(resumed,backfill.execute(command("resume")));
        assertEquals(committed,rows(day)); assertEquals(2,rows(day.plusDays(1)).get(0).get("total_requests"));
        assertEquals(1,jdbc.queryForObject("SELECT count(*) FROM ops.job_run_log WHERE job_name='request_hourly_rollup' "
                + "AND target_date=? AND metadata->>'operation_id'=?",Integer.class,day,operation.toString()));
        assertLineage();
        var expected=business(); backfill.execute(command("clean")); assertEquals(expected,business());
    }
    @Test void callerRollbackKeepsFailedRunAndRestoresDataAndOriginalLineage() {
        raw(day.atStartOfDay(zone).toInstant(),10); requests.buildDay(day); var previous=rows(day);
        raw(day.atStartOfDay(zone).toInstant().plusSeconds(1),90);
        var tx=new TransactionTemplate(new DataSourceTransactionManager(jdbc.getDataSource()));
        assertThrows(IllegalStateException.class,() -> tx.executeWithoutResult(status -> {
            requests.buildDay(day);
            assertEquals(1,jdbc.queryForObject("SELECT count(*) FROM ops.job_run_log WHERE status='RUNNING'",Integer.class));
            throw new IllegalStateException("caller rollback");
        }));
        assertEquals(previous,rows(day));
        assertEquals(1,jdbc.queryForObject("SELECT count(*) FROM ops.job_run_log WHERE job_name='request_hourly_rollup' "
                + "AND status='FAILED' AND error_message='data transaction rolled back'",Integer.class));
        assertLineage();
    }
    @Test void schedulerAndReplayRunRequestBranchUnderSameLockAsBackfill() {
        raw(day.atStartOfDay(zone).toInstant(),10);
        var lock=locks.lock(new LockConfiguration(Instant.now(),ShedLockedReportPipeline.LOCK_NAME,Duration.ofSeconds(10),Duration.ZERO)).orElseThrow();
        try {
            assertThrows(PipelineBusyException.class,() -> backfill.execute(command("busy")));
            assertThrows(PipelineBusyException.class,() -> pipeline.run(day,day));
            assertEquals(0,jdbc.queryForObject("SELECT count(*) FROM ops.job_run_log",Integer.class));
        } finally { lock.unlock(); }
        var clock=Clock.fixed(day.plusDays(1).atTime(2,0).atZone(zone).toInstant(),zone);
        new ReportPipelineScheduler(pipeline,jdbc,clock,Duration.ofMinutes(1)).trigger();
        assertEquals(1,rows(day).size()); var expected=business(); pipeline.run(day,day);
        assertEquals(expected,business()); assertLineage();
        assertEquals(2,jdbc.queryForObject("SELECT count(*) FROM ops.job_run_log WHERE job_name='request_hourly_rollup' AND status='SUCCESS'",Integer.class));
    }
    @Test void requestsEndpointRequiresBackfillCapabilityAndAuditsServerActor() throws Exception {
        raw(day.atStartOfDay(zone).toInstant(),10);
        String body="{\"from\":\"2026-09-22\",\"to\":\"2026-09-22\"}";
        for (String token:List.of("", "request-error-test")) {
            api.perform(post("/internal/jobs/requests/backfill").contentType("application/json").content(body)
                    .header("Idempotency-Key","http-fixture").header("Authorization","Bearer "+token))
                    .andExpect(token.isEmpty() ? status().isUnauthorized() : status().isForbidden());
        }
        assertEquals(0,jdbc.queryForObject("SELECT count(*) FROM ops.job_run_log",Integer.class));
        for (int attempt=0;attempt<2;attempt++) api.perform(post("/internal/jobs/requests/backfill")
                .contentType("application/json").content(body).header("Idempotency-Key","http-fixture")
                .header("Authorization","Bearer request-backfill-test")).andExpect(status().isOk());
        assertEquals(1,jdbc.queryForObject("SELECT count(*) FROM ops.job_run_log WHERE job_name='backfill_operation' "
                + "AND metadata->>'actor'='backfill-operator'",Integer.class));
        assertLineage();
    }
}

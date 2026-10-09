package com.company.report.integration;

import com.company.report.bootstrap.JobsConfiguration;
import com.company.report.shared.adapter.in.*;
import com.company.report.shared.adapter.in.web.OperatorCredentialFilter;
import com.company.report.shared.adapter.out.*;
import com.company.report.shared.application.*;
import com.company.report.shared.application.port.*;
import com.company.report.telemetry.adapter.out.*;
import com.company.report.telemetry.application.usecase.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.*;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Testcontainers
class BackfillResumeIntegrationTest {
    @Container static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:15-alpine")
            .withUsername("b2b_portal").withPassword("test").withDatabaseName("backfill_test")
            .withNetworkMode(System.getenv().getOrDefault("W4_TEST_NETWORK","bridge"));
    private JdbcTemplate jdbc;
    private BackfillUseCase backfill;
    private MockMvc api;
    private final LocalDate day=LocalDate.of(2026,9,20);
    @BeforeEach void setup() {
        jdbc=MockFleetEvents.migrate(POSTGRES);
        jdbc.execute("TRUNCATE ops.ingest_event,ops.job_run_log,ops.shedlock,rpt.vehicle_daily_snapshot,rpt.fleet_daily_rollup,rpt.org_daily_snapshot,rpt.user_daily_snapshot,rpt.telemetry_daily_snapshot,rpt.telemetry_daily_rollup CASCADE");
        var recorder=new PostgresJobRunRecorder(jdbc); var cfg=new JobsConfiguration(); var history=cfg.jobRunHistory(jdbc);
        var snapshot=new BuildTelemetryDailySnapshotService(new PostgresTelemetrySnapshotRepositoryAdapter(jdbc),recorder);
        var rollup=new BuildTelemetryDailyRollupService(new PostgresTelemetryRollupRepositoryAdapter(jdbc),recorder);
        backfill=cfg.backfill(jdbc,recorder,cfg.reportLockProvider(jdbc),cfg.dimTenantRefreshService(jdbc,recorder),
                cfg.buildVehicleDailySnapshotService(jdbc,recorder,history),cfg.buildFleetDailyRollupService(jdbc,recorder,history),
                snapshot,rollup,cfg.buildOrgDailySnapshotService(jdbc,recorder,history),cfg.buildUserDailySnapshotService(jdbc,recorder),
                new com.company.report.errorcase.application.usecase.RequestHourlyRollupService(new com.company.report.errorcase.adapter.out.PostgresRequestHourlyRollupRepositoryAdapter(jdbc),recorder),"PT10S","PT0S");
        var factory=new StaticListableBeanFactory(Map.of("backfill",backfill));
        api=MockMvcBuilders.standaloneSetup(new BackfillController(factory.getBeanProvider(BackfillUseCase.class),true))
                .setControllerAdvice(new GlobalExceptionHandler())
                .addFilters(new OperatorCredentialFilter("error-test","backfill-test",MockFleetEvents.JSON.findAndRegisterModules())).build();
        jdbc.update("""
            INSERT INTO ops.ingest_event(event_id,occurred_at,event_type,tenant_path,payload)
            VALUES (?,'2026-09-20T08:00:00+07','vehicle.state.changed','vn.xanh_ha_noi.cau_giay',
              '{"vehicle_id":1001,"vin":"RLLV0000000001001","status":"OPERATIONAL","sync_status":"LINKED","driver_id":null,"deleted_at":null}')
            """,UUID.randomUUID());
    }
    private BackfillUseCase.Command command(String job,LocalDate from,LocalDate to,String key) {
        return new BackfillUseCase.Command(job,from,to,key,"backfill-operator","test-trace");
    }
    private BackfillUseCase.Result buildFleet(int days) { return backfill.execute(command("pipeline",day,day.plusDays(days-1),"seed-fleet")); }
    private void ping(LocalDate date,int soh) {
        jdbc.update("INSERT INTO ops.ingest_event(event_id,occurred_at,event_type,tenant_path,payload) VALUES (?,?::date::timestamp AT TIME ZONE 'Asia/Ho_Chi_Minh','telemetry.ping','vn.xanh_ha_noi.cau_giay',?::jsonb)",
                UUID.randomUUID(),date,"{\"vehicle_id\":1001,\"odometer\":15000,\"soh\":"+soh+",\"cell_temp_max\":60,\"revision\":1}");
    }
    @Test void rollbackResumeAndOverlappingCommandsKeepCommittedLineage() {
        buildFleet(2); ping(day,70); ping(day.plusDays(1),60);
        jdbc.execute("CREATE FUNCTION fail_day() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN IF NEW.snapshot_date='2026-09-21' THEN RAISE EXCEPTION 'test outage'; END IF; RETURN NEW; END $$");
        jdbc.execute("CREATE TRIGGER fail_day BEFORE INSERT OR UPDATE ON rpt.telemetry_daily_rollup FOR EACH ROW EXECUTE FUNCTION fail_day()");
        var c=command("telemetry",day,day.plusDays(1),"resume-fixture");
        try { assertThrows(OperationsUnavailableException.class,() -> backfill.execute(c)); }
        finally { jdbc.execute("DROP TRIGGER fail_day ON rpt.telemetry_daily_rollup"); jdbc.execute("DROP FUNCTION fail_day()"); }
        var snapshots=jdbc.queryForList("SELECT * FROM rpt.telemetry_daily_snapshot ORDER BY snapshot_date");
        var committed=jdbc.queryForList("SELECT * FROM rpt.telemetry_daily_rollup WHERE snapshot_date=? ORDER BY scope_path",day);
        var resumed=backfill.execute(c);
        assertEquals(4,resumed.steps().size()); assertEquals(resumed,backfill.execute(c));
        assertEquals(snapshots,jdbc.queryForList("SELECT * FROM rpt.telemetry_daily_snapshot ORDER BY snapshot_date"));
        assertEquals(committed,jdbc.queryForList("SELECT * FROM rpt.telemetry_daily_rollup WHERE snapshot_date=? ORDER BY scope_path",day));
        assertEquals(0,jdbc.queryForObject("SELECT count(*) FROM ops.job_run_log WHERE status='RUNNING'",Integer.class));
        assertThrows(PipelineBusyException.class,() -> backfill.execute(command("telemetry",day,day,c.key())));
        backfill.execute(command("telemetry",day.plusDays(1),day.plusDays(1),"overlap"));
        assertEquals(snapshots,jdbc.queryForList("SELECT * FROM rpt.telemetry_daily_snapshot ORDER BY snapshot_date"));
        assertEquals(14,jdbc.queryForObject("SELECT count(*) FROM rpt.telemetry_daily_rollup",Integer.class));
        assertEquals(0,jdbc.queryForObject("SELECT count(*) FROM rpt.fleet_daily_rollup f FULL JOIN rpt.telemetry_daily_rollup t USING(snapshot_date,scope_path) WHERE f.total_vehicles IS DISTINCT FROM t.vehicles_total",Integer.class));
        assertTrue(resumed.steps().stream().allMatch(step -> !step.dataRunIds().isEmpty()));
        // Simulate the commit/log window: a successful data checkpoint proves this run committed.
        UUID committedRun=resumed.steps().get(0).dataRunIds().get(0);
        jdbc.update("UPDATE ops.job_run_log SET status='RUNNING',records_processed=0 WHERE run_id=?",committedRun);
        jdbc.update("UPDATE ops.job_run_log SET status='FAILED' WHERE run_id=?",resumed.operationId());
        assertEquals(resumed,backfill.execute(c));
        assertEquals("SUCCESS",jdbc.queryForObject("SELECT status FROM ops.job_run_log WHERE run_id=?",String.class,committedRun));
        assertEquals("backfill-operator",jdbc.queryForObject("SELECT metadata->>'actor' FROM ops.job_run_log WHERE run_id=?",String.class,resumed.operationId()));
    }
    @Test void pipelineExpandsCascadeAndRefusesMissingPreviousDay() {
        buildFleet(3);
        var cascade=backfill.execute(command("pipeline",day,day,"cascade"));
        assertEquals(day.plusDays(2),cascade.expandedTo()); assertEquals(24,cascade.steps().size());
        jdbc.update("DELETE FROM ops.job_run_log WHERE job_name='fleet_vehicle_snapshot' AND target_date=?",day.plusDays(1));
        var failure=assertThrows(IllegalArgumentException.class,() -> backfill.execute(command("pipeline",day.plusDays(2),day.plusDays(2),"missing-previous")));
        assertTrue(failure.getMessage().contains(day.plusDays(1).toString()));
    }
    @Test void apiChecksCapabilitiesKeyAndRangeBeforeWriting() throws Exception {
        String range="{\"from\":\"2026-09-20\",\"to\":\"2026-09-20\"}";
        var request=post("/internal/jobs/pipeline/backfill").contentType("application/json").content(range).header("Idempotency-Key","api-fixture");
        api.perform(request).andExpect(status().isUnauthorized());
        api.perform(post("/internal/jobs/pipeline/backfill").contentType("application/json").content(range).header("Authorization","Bearer error-test")).andExpect(status().isForbidden());
        api.perform(post("/internal/jobs/pipeline/backfill").contentType("application/json").content(range).header("Authorization","Bearer backfill-test")).andExpect(status().isUnprocessableEntity());
        assertEquals(0,jdbc.queryForObject("SELECT count(*) FROM ops.job_run_log",Integer.class));
        api.perform(request.header("Authorization","Bearer backfill-test")).andExpect(status().isOk());
        api.perform(request).andExpect(status().isOk());
        assertEquals(1,jdbc.queryForObject("SELECT count(*) FROM ops.job_run_log WHERE job_name='backfill_operation'",Integer.class));
        api.perform(post("/internal/jobs/unsupported/backfill").contentType("application/json").content(range).header("Authorization","Bearer backfill-test").header("Idempotency-Key","bad-job")).andExpect(status().isUnprocessableEntity());
        assertThrows(IllegalArgumentException.class,() -> backfill.execute(command("pipeline",day,day.plusDays(30),"oversize")));
    }
    @Test void lateScannerRetriesUntilRollupAcknowledgesRawEvents() {
        buildFleet(1); ping(day,70);
        var scheduler=new LateTelemetryRebuildScheduler(jdbc,backfill);
        scheduler.rebuild();
        var original=jdbc.queryForList("SELECT * FROM rpt.telemetry_daily_snapshot");
        int operations=jdbc.queryForObject("SELECT count(*) FROM ops.job_run_log WHERE job_name='backfill_operation'",Integer.class);
        scheduler.rebuild();
        assertEquals(operations,jdbc.queryForObject("SELECT count(*) FROM ops.job_run_log WHERE job_name='backfill_operation'",Integer.class));
        ping(day,65);
        jdbc.execute("CREATE FUNCTION fail_scanner() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN RAISE EXCEPTION 'outage'; END $$");
        jdbc.execute("CREATE TRIGGER fail_scanner BEFORE INSERT OR UPDATE ON rpt.telemetry_daily_rollup FOR EACH ROW EXECUTE FUNCTION fail_scanner()");
        try { scheduler.rebuild(); }
        finally { jdbc.execute("DROP TRIGGER fail_scanner ON rpt.telemetry_daily_rollup"); jdbc.execute("DROP FUNCTION fail_scanner()"); }
        scheduler.rebuild();
        assertEquals(2,jdbc.queryForObject("SELECT count(*) FROM rpt.telemetry_daily_snapshot",Integer.class));
        assertEquals(original.get(0),jdbc.queryForList("SELECT * FROM rpt.telemetry_daily_snapshot WHERE revision=1").get(0));
        int done=jdbc.queryForObject("SELECT count(*) FROM ops.job_run_log WHERE job_name='backfill_operation'",Integer.class);
        scheduler.rebuild();
        assertEquals(done,jdbc.queryForObject("SELECT count(*) FROM ops.job_run_log WHERE job_name='backfill_operation'",Integer.class));
    }
    @Test void liveWriterRemainsExcludedAfterItsLeaseExpires() throws Exception {
        var provider=new JobsConfiguration().reportLockProvider(jdbc);
        var configuration=new net.javacrumbs.shedlock.core.LockConfiguration(Instant.now(),ShedLockedReportPipeline.LOCK_NAME,Duration.ofMillis(200),Duration.ZERO);
        var owner=provider.lock(configuration).orElseThrow();
        try {
            Thread.sleep(250);
            assertTrue(provider.lock(new net.javacrumbs.shedlock.core.LockConfiguration(Instant.now(),ShedLockedReportPipeline.LOCK_NAME,Duration.ofSeconds(2),Duration.ZERO)).isEmpty());
        } finally { owner.unlock(); }
        provider.lock(new net.javacrumbs.shedlock.core.LockConfiguration(Instant.now(),ShedLockedReportPipeline.LOCK_NAME,Duration.ofSeconds(2),Duration.ZERO)).orElseThrow().unlock();
    }

    @Test void blockedStepStopsBeforeLeaseAndCanResume() throws Exception {
        buildFleet(1); ping(day,70);
        var workers=Executors.newSingleThreadExecutor();
        var c=command("telemetry",day,day,"timeout");
        try (var blocker=jdbc.getDataSource().getConnection()) {
            blocker.setAutoCommit(false); blocker.createStatement().execute("LOCK rpt.telemetry_daily_rollup IN ACCESS EXCLUSIVE MODE");
            long start=System.nanoTime();
            try {
                var future=workers.submit(() -> backfill.execute(c));
                assertThrows(ExecutionException.class,() -> future.get(8,TimeUnit.SECONDS));
                assertTrue(System.nanoTime()-start < Duration.ofSeconds(9).toNanos());
            } finally { blocker.rollback(); }
        } finally { workers.shutdownNow(); }
        assertEquals("SUCCESS",backfill.execute(c).status());
    }
}

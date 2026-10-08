package com.company.report.integration;

import com.company.report.ingest.adapter.in.IngestEventController;
import com.company.report.ingest.adapter.out.PostgresIngestEventRepositoryAdapter;
import com.company.report.ingest.application.usecase.IngestEventService;
import com.company.report.shared.adapter.in.GlobalExceptionHandler;
import com.company.report.shared.adapter.out.PostgresJobRunRecorder;
import com.company.report.telemetry.adapter.out.*;
import com.company.report.telemetry.application.usecase.*;
import org.junit.jupiter.api.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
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
class LateTelemetryCorrectionTest {
    @Container static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:15-alpine")
            .withUsername("b2b_portal").withPassword("test").withDatabaseName("late_telemetry")
            .withNetworkMode(System.getenv().getOrDefault("W4_TEST_NETWORK","bridge"));
    private JdbcTemplate jdbc;
    private MockMvc api;
    private BuildTelemetryDailySnapshotService snapshots;
    private BuildTelemetryDailyRollupService rollups;
    private final LocalDate day = LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh")).minusDays(1);
    @BeforeEach void setup() {
        jdbc = MockFleetEvents.migrate(POSTGRES);
        jdbc.execute("TRUNCATE ops.ingest_event,ops.job_run_log,rpt.telemetry_daily_snapshot,rpt.telemetry_daily_rollup,rpt.vehicle_daily_snapshot CASCADE");
        var recorder = new PostgresJobRunRecorder(jdbc);
        snapshots = new BuildTelemetryDailySnapshotService(new PostgresTelemetrySnapshotRepositoryAdapter(jdbc),recorder);
        rollups = new BuildTelemetryDailyRollupService(new PostgresTelemetryRollupRepositoryAdapter(jdbc),recorder);
        api = MockMvcBuilders.standaloneSetup(new IngestEventController(
                new IngestEventService(new PostgresIngestEventRepositoryAdapter(jdbc)),MockFleetEvents.JSON))
                .setControllerAdvice(new GlobalExceptionHandler()).build();
        jdbc.update("""
            INSERT INTO rpt.vehicle_daily_snapshot(snapshot_date,vehicle_id,country_code,owning_tenant_path,
                owning_tenant_id,vin,status,has_active_driver,unassigned_days,is_new,status_changed)
            SELECT ?,1001,'vn',tenant_path,tenant_id,'CORRECTION-1001','OPERATIONAL',false,0,false,false
            FROM rpt.dim_tenant WHERE tenant_path = 'vn.xanh_ha_noi.cau_giay'
            """,day);
    }
    private String body(UUID id,int soh,int temp,String time,int revision) throws Exception {
        // Use the checked-in correction fixture; move its measurement day to the test's D.
        try (var fixture=getClass().getResourceAsStream("/telemetry/correction-d-plus-one.jsonl")) {
            var event=(com.fasterxml.jackson.databind.node.ObjectNode)MockFleetEvents.JSON.readTree(
                new String(Objects.requireNonNull(fixture).readAllBytes(),java.nio.charset.StandardCharsets.UTF_8).lines().findFirst().orElseThrow());
            event.put("event_id",id.toString()); event.put("occurred_at",day+"T"+time+"+07:00");
            var payload=(com.fasterxml.jackson.databind.node.ObjectNode)event.get("payload");
            payload.put("soh",soh); payload.put("cell_temp_max",temp); payload.put("revision",revision); payload.put("measurement_date",day.toString());
            return event.toString();
        }
    }
    private UUID ingest(int soh,int temp,String time,int revision) throws Exception {
        UUID id = UUID.randomUUID();
        api.perform(post("/api/v1/events").contentType("application/json").content(body(id,soh,temp,time,revision)))
                .andExpect(status().isOk());
        return id;
    }
    private List<Map<String,Object>> history() {
        return jdbc.queryForList("SELECT * FROM rpt.telemetry_daily_snapshot ORDER BY vehicle_id,revision");
    }
    private int kpi(String column) {
        return jdbc.queryForObject("SELECT " + column + " FROM rpt.telemetry_daily_rollup WHERE snapshot_date = ? AND scope_path = 'vn'",Integer.class,day);
    }
    @Test void correctionThroughIngestKeepsHistoryAndLineageAndChangesKpiOnlyOnD() throws Exception {
        // The initial reading was received on D; its correction is received on D+1 by the DB clock.
        UUID baseline = ingest(90,35,"23:59:59",999);
        jdbc.update("UPDATE ops.ingest_event SET created_at = occurred_at WHERE event_id = ?",baseline);
        assertEquals(1,snapshots.buildSnapshot(day)); rollups.buildRollup(day);
        var original = history().get(0);
        assertEquals(1,original.get("revision")); assertEquals(0,kpi("vehicles_soh_below_80"));
        UUID correction = ingest(70,60,"23:59:59",1);
        assertEquals(day.plusDays(1),jdbc.queryForObject("SELECT (created_at AT TIME ZONE 'Asia/Ho_Chi_Minh')::date FROM ops.ingest_event WHERE event_id = ?",LocalDate.class,correction));
        assertEquals(1,snapshots.buildSnapshot(day)); rollups.buildRollup(day);
        assertEquals(original,history().get(0)); assertEquals(2,history().size());
        assertEquals(1,kpi("vehicles_soh_below_80")); assertEquals(1,kpi("vehicles_temp_alert"));
        api.perform(post("/api/v1/events").contentType("application/json").content(body(correction,70,60,"23:59:59",1)))
                .andExpect(status().isOk());
        for (int i=0;i<2;i++) { assertEquals(0,snapshots.buildSnapshot(day)); rollups.buildRollup(day); }
        assertEquals(original,history().get(0)); assertEquals(2,history().size());
        assertEquals(0,jdbc.queryForObject("SELECT count(*) FROM rpt.telemetry_daily_snapshot WHERE snapshot_date = ?",Integer.class,day.plusDays(1)));
        var context = jdbc.queryForObject("SELECT metadata::text FROM ops.job_run_log WHERE job_name = 'telemetry_daily_rollup' AND status = 'SUCCESS' ORDER BY started_at DESC LIMIT 1",String.class);
        assertTrue(context.contains("late_telemetry")); assertTrue(context.contains(correction.toString()));
        assertTrue(context.contains("\"revision\": 2")); assertTrue(context.contains(day.toString()));
        assertEquals(0,jdbc.queryForObject("SELECT count(*) FROM rpt.telemetry_daily_snapshot s LEFT JOIN ops.job_run_log l ON s.job_run_id = l.run_id WHERE l.status IS DISTINCT FROM 'SUCCESS'",Integer.class));
        var artifacts=java.nio.file.Path.of(System.getenv().getOrDefault("J2_ARTIFACT_DIR","/tmp/j2-w4-artifacts"));
        java.nio.file.Files.createDirectories(artifacts);
        MockFleetEvents.JSON.writerWithDefaultPrettyPrinter().writeValue(artifacts.resolve("correction-reconciliation.json").toFile(),
            Map.of("day",day.toString(),"original_revision",original,"history_after_replay",history(),
                "rollup",jdbc.queryForList("SELECT * FROM rpt.telemetry_daily_rollup WHERE snapshot_date=? ORDER BY scope_path",day),
                "rollup_metadata",MockFleetEvents.JSON.readTree(context),"old_revision_and_lineage_unchanged",true));
        // A later received older measurement cannot replace the selected final measurement.
        ingest(99,20,"00:00:00",7); assertEquals(0,snapshots.buildSnapshot(day));
        // A new event with identical selected metrics is also a no-op.
        ingest(70,60,"23:59:59",500); assertEquals(0,snapshots.buildSnapshot(day));
        assertEquals(2,history().size());
    }
    @Test void twoWorkersAndRollupFailureRecoverWithoutExtraRevision() throws Exception {
        ingest(90,35,"23:59:59",1); snapshots.buildSnapshot(day); rollups.buildRollup(day);
        var original = history().get(0);
        ingest(65,65,"23:59:59",1);
        var workers = Executors.newFixedThreadPool(2);
        try {
            var a = workers.submit(() -> snapshots.buildSnapshot(day));
            var b = workers.submit(() -> snapshots.buildSnapshot(day));
            assertEquals(1,a.get(10,TimeUnit.SECONDS)+b.get(10,TimeUnit.SECONDS));
        } finally { workers.shutdownNow(); }
        jdbc.execute("CREATE FUNCTION fail_rollup() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN RAISE EXCEPTION 'test outage'; END $$");
        jdbc.execute("CREATE TRIGGER fail_rollup BEFORE INSERT OR UPDATE ON rpt.telemetry_daily_rollup FOR EACH ROW EXECUTE FUNCTION fail_rollup()");
        try { assertThrows(RuntimeException.class,() -> rollups.buildRollup(day)); }
        finally { jdbc.execute("DROP TRIGGER fail_rollup ON rpt.telemetry_daily_rollup"); jdbc.execute("DROP FUNCTION fail_rollup()"); }
        assertEquals(0,snapshots.buildSnapshot(day)); rollups.buildRollup(day);
        assertEquals(2,history().size()); assertEquals(original,history().get(0));
        assertEquals(1,kpi("vehicles_soh_below_80"));
        ingest(55,70,"23:59:59",1); assertEquals(1,snapshots.buildSnapshot(day)); rollups.buildRollup(day);
        assertEquals(3,history().size()); assertEquals(original,history().get(0));
    }
    @Test void rejectsMeasurementDateOnTheOtherSideOfTimezoneBoundary() throws Exception {
        api.perform(post("/api/v1/events").contentType("application/json")
                .content(body(UUID.randomUUID(),90,35,"00:00:00",1).replace("\"measurement_date\":\""+day,"\"measurement_date\":\""+day.minusDays(1))))
                .andExpect(status().isUnprocessableEntity());
        assertEquals(0,jdbc.queryForObject("SELECT count(*) FROM ops.ingest_event",Integer.class));
    }
}

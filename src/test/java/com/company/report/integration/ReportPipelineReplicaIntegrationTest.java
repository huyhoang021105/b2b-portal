package com.company.report.integration;

import org.junit.jupiter.api.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.junit.jupiter.*;
import org.testcontainers.lifecycle.Startables;
import org.testcontainers.utility.MountableFile;
import com.github.dockerjava.api.model.ExposedPort;
import java.net.URI;
import java.net.http.*;
import java.nio.file.Path;
import java.sql.Connection;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.BooleanSupplier;
import java.util.stream.Stream;
import static org.junit.jupiter.api.Assertions.*;

@Testcontainers
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class ReportPipelineReplicaIntegrationTest {
    private static final String NETWORK = System.getenv().getOrDefault("W4_TEST_NETWORK","bridge");
    @Container static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:15-alpine")
            .withDatabaseName("replica_test").withUsername("b2b_portal").withPassword("test").withNetworkMode(NETWORK);
    private static final String ERROR_TOKEN = UUID.randomUUID().toString(), BACKFILL_TOKEN = UUID.randomUUID().toString();
    private static final HttpClient HTTP = HttpClient.newHttpClient();
    private static final LocalDate DAY = LocalDate.of(2026,9,22);
    private static GenericContainer<?> first, second;
    private static JdbcTemplate jdbc;
    @BeforeAll static void startReplicas() {
        jdbc = MockFleetEvents.migrate(POSTGRES);
        String databaseHost = POSTGRES.getContainerInfo().getNetworkSettings().getNetworks().get(NETWORK).getIpAddress();
        first = replica(databaseHost); second = replica(databaseHost);
        Startables.deepStart(Stream.of(first,second)).join();
        jdbc.update("""
            INSERT INTO ops.ingest_event(event_id,occurred_at,event_type,tenant_path,payload)
            VALUES (?,'2026-09-22T08:00:00+07','vehicle.state.changed','vn.xanh_ha_noi.cau_giay',
              '{"vehicle_id":1001,"vin":"RLLV0000000001001","status":"OPERATIONAL","sync_status":"LINKED","driver_id":null,"deleted_at":null}'::jsonb)
            """,UUID.randomUUID());
    }
    private static GenericContainer<?> replica(String host) {
        return new GenericContainer<>("eclipse-temurin:17-jre").withNetworkMode(NETWORK).withExposedPorts(8080)
            .withCopyFileToContainer(MountableFile.forHostPath(Path.of("build/libs/report-service-0.0.1-SNAPSHOT.jar")),"/app.jar")
            .withEnv("DB_HOST",host).withEnv("DB_NAME","replica_test").withEnv("DB_USER","b2b_portal").withEnv("DB_PASSWORD","test")
            .withEnv("ERROR_CASE_WRITE_TOKEN",ERROR_TOKEN).withEnv("BACKFILL_TOKEN",BACKFILL_TOKEN)
            .withEnv("REPORT_API_TOKENS","replica-read:7005")
            .withEnv("JOBS_REPLAY_ENABLED","true").withEnv("JOBS_SCHEDULER_ENABLED","true")
            .withEnv("JOBS_SCHEDULER_CRON","0 0 2 1 1 *").withEnv("JOBS_LOCK_MAXIMUM","PT8S").withEnv("JOBS_LOCK_MINIMUM","PT0S")
            .withCommand("java","-Xmx192m","-jar","/app.jar")
            .waitingFor(Wait.forHttp("/actuator/health/readiness").forPort(8080).withStartupTimeout(Duration.ofSeconds(90)));
    }
    @AfterAll static void stopReplicas() {
        if (first != null) first.stop(); if (second != null) second.stop();
    }
    private static HttpRequest request(GenericContainer<?> app,String method,String path,String token,String body,String key) {
        var builder = HttpRequest.newBuilder(URI.create("http://" + app.getHost() + ":" + app.getMappedPort(8080) + path))
                .timeout(Duration.ofSeconds(30)).header("Content-Type","application/json");
        if (token != null) builder.header("Authorization","Bearer " + token);
        if (key != null) builder.header("Idempotency-Key",key);
        return builder.method(method,HttpRequest.BodyPublishers.ofString(body)).build();
    }
    private static HttpResponse<String> send(GenericContainer<?> app,String method,String path,String token,String body,String key) throws Exception {
        return HTTP.send(request(app,method,path,token,body,key),HttpResponse.BodyHandlers.ofString());
    }
    private static String range(LocalDate day) { return "{\"from\":\"" + day + "\",\"to\":\"" + day + "\"}"; }
    private static void await(BooleanSupplier condition, int seconds) throws Exception {
        long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(seconds);
        while (!condition.getAsBoolean()) { if (System.nanoTime() > end) fail("condition did not complete before deadline"); Thread.sleep(100); }
    }
    private static int runs(LocalDate day,String status) {
        return jdbc.queryForObject("SELECT count(*) FROM ops.job_run_log WHERE job_name = 'report_write_pipeline' AND target_date = ? AND status = ?",Integer.class,day,status);
    }
    @Test @Order(1) void twoRealContainersContendForOnePipelineWriter() throws Exception {
        assertNotEquals(first.getContainerId(),second.getContainerId());
        assertEquals(401,send(first,"POST","/%69nternal/jobs/pipeline/replay",null,range(DAY),null).statusCode());
        try (Connection blocker = jdbc.getDataSource().getConnection()) {
            blocker.setAutoCommit(false); blocker.createStatement().execute("LOCK rpt.dim_tenant IN ACCESS EXCLUSIVE MODE");
            try {
                var owner = HTTP.sendAsync(request(first,"POST","/internal/jobs/pipeline/replay",BACKFILL_TOKEN,range(DAY),null),HttpResponse.BodyHandlers.ofString());
                await(() -> runs(DAY,"RUNNING") == 1,5);
                assertEquals(409,send(second,"POST","/internal/jobs/pipeline/replay",BACKFILL_TOKEN,range(DAY),null).statusCode());
                assertEquals(1,runs(DAY,"RUNNING"));
                assertTrue(jdbc.queryForObject("SELECT lock_until > (clock_timestamp() AT TIME ZONE 'UTC') FROM ops.shedlock WHERE name = 'report-write-pipeline'",Boolean.class));
                blocker.commit(); var result = owner.get(15,TimeUnit.SECONDS); assertEquals(200,result.statusCode(),result.body());
            } finally { blocker.rollback(); }
        }
        assertEquals(1,runs(DAY,"SUCCESS"));
        assertEquals(1,jdbc.queryForObject("SELECT total_vehicles FROM rpt.fleet_daily_rollup WHERE snapshot_date = ? AND scope_path = 'vn'",Integer.class,DAY));
        assertEquals(0,jdbc.queryForObject("SELECT count(*) FROM rpt.vehicle_daily_snapshot WHERE snapshot_date = ? AND job_run_id IS NULL",Integer.class,DAY));
    }
    @Test @Order(2) void patchUsesServerPrincipalAndChecksCapabilitiesAndIdempotency() throws Exception {
        UUID event = UUID.randomUUID();
        String body = "{\"event_id\":\"" + event + "\",\"occurred_at\":\"2026-09-22T02:00:00Z\",\"event_type\":\"ops.error\",\"tenant_path\":\"vn.xanh_ha_noi.cau_giay\",\"payload\":{\"source\":\"VEHICLE_COMMAND\",\"component\":\"relay\",\"error_code\":\"failed\",\"resource_id\":\"api-fixture\",\"severity\":\"P1\"}}";
        assertEquals(200,send(first,"POST","/api/v1/events",null,body,null).statusCode());
        assertTrue(send(second,"POST","/api/v1/events",null,body,null).body().contains("\"is_duplicate\":true"));
        String id = jdbc.queryForObject("SELECT id FROM ops.error_case",String.class), path = "/error-cases/" + id;
        String update = "{\"status\":\"ACKNOWLEDGED\",\"assignee_user_id\":\"oncall\",\"resolution_note\":\"checking\",\"actor_id\":\"spoofed\"}";
        String key = UUID.randomUUID().toString();
        assertEquals(401,send(first,"PATCH",path,null,update,key).statusCode());
        assertEquals(401,send(first,"PATCH",path,"invalid",update,key).statusCode());
        assertEquals(403,send(first,"PATCH",path,BACKFILL_TOKEN,update,key).statusCode());
        assertEquals(403,send(first,"POST","/internal/jobs/pipeline/replay",ERROR_TOKEN,range(DAY),null).statusCode());
        assertEquals(422,send(first,"PATCH",path,ERROR_TOKEN,update,null).statusCode());
        assertEquals(422,send(first,"PATCH",path,ERROR_TOKEN,"{\"status\":\"INVALID\"}",key).statusCode());
        assertEquals(200,send(first,"PATCH",path,ERROR_TOKEN,update,key).statusCode());
        assertEquals(200,send(second,"PATCH",path,ERROR_TOKEN,update,key).statusCode());
        assertEquals(1,jdbc.queryForObject("SELECT count(*) FROM ops.error_case_audit WHERE kind = 'COMMAND'",Integer.class));
        assertEquals("error-case-operator",jdbc.queryForObject("SELECT actor FROM ops.error_case_audit WHERE kind = 'COMMAND'",String.class));
        assertEquals(409,send(second,"PATCH",path,ERROR_TOKEN,"{\"status\":\"IN_PROGRESS\"}",key).statusCode());
        assertEquals(404,send(second,"PATCH","/error-cases/unknown",ERROR_TOKEN,update,UUID.randomUUID().toString()).statusCode());
        assertEquals(200,send(first,"PATCH",path,ERROR_TOKEN,"{\"status\":\"WONT_FIX\"}",UUID.randomUUID().toString()).statusCode());
        assertEquals(409,send(second,"PATCH",path,ERROR_TOKEN,update,UUID.randomUUID().toString()).statusCode());
        var get = send(first,"GET","/reports/error-cases?scope_path=vn.xanh_ha_noi.cau_giay","replica-read","",null);
        assertEquals(200,get.statusCode()); assertTrue(get.body().contains("\"due_at\"")); assertTrue(get.body().contains("\"assignee_user_id\":\"oncall\""));
        assertEquals(401,send(first,"GET","/%72eports/error-cases?scope_path=vn.xanh_ha_noi.cau_giay",null,"",null).statusCode());
    }
    @Test @Order(3) void killOwnerKeepsLeaseUntilExpiryAndRestartCanRunAgain() throws Exception {
        LocalDate day = DAY.plusDays(1);
        try (Connection blocker = jdbc.getDataSource().getConnection()) {
            blocker.setAutoCommit(false); blocker.createStatement().execute("LOCK rpt.dim_tenant IN ACCESS EXCLUSIVE MODE");
            try {
                var interrupted = HTTP.sendAsync(request(first,"POST","/internal/jobs/pipeline/replay",BACKFILL_TOKEN,range(day),null),HttpResponse.BodyHandlers.ofString());
                await(() -> runs(day,"RUNNING") == 1,5);
                first.getDockerClient().killContainerCmd(first.getContainerId()).withSignal("KILL").exec();
                assertEquals(409,send(second,"POST","/internal/jobs/pipeline/replay",BACKFILL_TOKEN,range(day),null).statusCode());
                assertEquals(0,jdbc.queryForObject("SELECT count(*) FROM rpt.vehicle_daily_snapshot WHERE snapshot_date = ?",Integer.class,day));
                interrupted.cancel(true);
            } finally { blocker.rollback(); }
        }
        await(() -> Boolean.TRUE.equals(jdbc.queryForObject("SELECT lock_until <= (clock_timestamp() AT TIME ZONE 'UTC') FROM ops.shedlock WHERE name = 'report-write-pipeline'",Boolean.class)),12);
        assertEquals(200,send(second,"POST","/internal/jobs/pipeline/replay",BACKFILL_TOKEN,range(day),null).statusCode());
        assertEquals(1,runs(day,"SUCCESS"));
        // A killed run stays visible for later operator reconciliation; it never becomes a false SUCCESS.
        assertEquals(1,runs(day,"RUNNING"));
        first.getDockerClient().startContainerCmd(first.getContainerId()).exec();
        int restartedPort = Integer.parseInt(first.getDockerClient().inspectContainerCmd(first.getContainerId()).exec()
                .getNetworkSettings().getPorts().getBindings().get(ExposedPort.tcp(8080))[0].getHostPortSpec());
        await(() -> {
            try { return HTTP.send(HttpRequest.newBuilder(URI.create("http://" + first.getHost() + ":" + restartedPort + "/health/ready")).timeout(Duration.ofSeconds(1)).GET().build(),HttpResponse.BodyHandlers.discarding()).statusCode() == 200; }
            catch (Exception ex) { return false; }
        },45);
    }
}

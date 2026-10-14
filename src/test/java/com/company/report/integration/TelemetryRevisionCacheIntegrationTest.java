package com.company.report.integration;

import com.company.report.App;
import com.company.report.shared.adapter.out.PostgresDatasetRevisionWriter;
import com.company.report.shared.application.JobNames;
import com.company.report.telemetry.adapter.out.*;
import com.company.report.telemetry.application.usecase.*;
import com.fasterxml.jackson.databind.*;
import io.micrometer.core.instrument.MeterRegistry;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.*;
import java.sql.Timestamp;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(classes=App.class,webEnvironment=SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties={"reports.api-tokens=self:7002,tree:7005,global:7036", "reports.cache.enabled=true",
                "reports.cache.pause-after-failure=PT0S", "spring.data.redis.timeout=200ms"})
@Testcontainers
class TelemetryRevisionCacheIntegrationTest {
    @Container @ServiceConnection static final PostgreSQLContainer<?> DB=new PostgreSQLContainer<>("postgres:15-alpine")
            .withUsername("b2b_portal").withPassword("test")
            .withNetworkMode(System.getenv().getOrDefault("W4_TEST_NETWORK","bridge"));
    @Container static final GenericContainer<?> REDIS=new GenericContainer<>("redis:7-alpine").withExposedPorts(6379)
            .withNetworkMode(System.getenv().getOrDefault("W4_TEST_NETWORK","bridge"));
    @DynamicPropertySource static void redis(DynamicPropertyRegistry values) {
        values.add("spring.data.redis.host",REDIS::getHost);values.add("spring.data.redis.port",()->REDIS.getMappedPort(6379));
    }
    private static final String NODE="vn.xanh_ha_noi", TEL="telemetry_daily_snapshot", ROLLUP="telemetry_daily_rollup";
    private static final LocalDate DAY=LocalDate.of(2026,9,22);
    @Autowired private TestRestTemplate http;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private StringRedisTemplate redis;
    @Autowired private MeterRegistry meters;
    @Autowired private ObjectMapper json;
    @Autowired private BuildTelemetryDailySnapshotService snapshots;
    @Autowired private BuildTelemetryDailyRollupService rollups;
    private TransactionTemplate tx;
    @BeforeEach void fixture() {
        jdbc.execute("TRUNCATE rpt.telemetry_daily_snapshot,rpt.telemetry_daily_rollup,rpt.vehicle_daily_snapshot,ops.job_run_log,ops.ingest_event CASCADE");
        jdbc.update("DELETE FROM ops.dataset_revision WHERE dataset IN (?,?,?)",JobNames.FLEET_VEHICLE_SNAPSHOT,TEL,ROLLUP);
        jdbc.update("DELETE FROM identity.tenant WHERE id IN (8100,8101,8102)");
        jdbc.update("UPDATE authz.user_role_assignment SET active=true,revoked_at=NULL WHERE user_account_id=7005");
        new ResourceDatabasePopulator(new ClassPathResource("telemetry/scoped-daily.sql")).execute(jdbc.getDataSource());
        try(var connection=redis.getConnectionFactory().getConnection()) {connection.serverCommands().flushDb();}
        tx=new TransactionTemplate(new DataSourceTransactionManager(jdbc.getDataSource()));
        tx.executeWithoutResult(status->{bump(JobNames.FLEET_VEHICLE_SNAPSHOT);bump(TEL);});
    }
    private void bump(String dataset) {new PostgresDatasetRevisionWriter(jdbc).bump(dataset,DAY);}
    private long revision(String dataset) {return jdbc.queryForObject("SELECT coalesce(sum(revision),0) FROM ops.dataset_revision WHERE dataset=?",Long.class,dataset);}
    private ResponseEntity<String> read(String route,String token,String query) {
        var headers=new HttpHeaders();headers.setBearerAuth(token);
        return http.exchange("/telemetry/"+route+"?date="+DAY+"&scope_path="+NODE+query,HttpMethod.GET,new HttpEntity<>(headers),String.class);
    }
    private JsonNode ok(String route,String token,String query) throws Exception {
        var response=read(route,token,query);assertEquals(HttpStatus.OK,response.getStatusCode(),response.getBody());
        assertEquals("no-store",response.getHeaders().getCacheControl());return json.readTree(response.getBody());
    }
    private double hits() {var counter=meters.find("report.cache").tag("result","hit").counter();return counter==null?0:counter.count();}
    private String cursor() throws Exception {return ok("vehicles","tree","&page_size=1").path("meta").get("next_cursor").asText();}

    @Test void bothRoutesHitCacheAndAlwaysRecheckScopeAndRevocation() throws Exception {
        for(String route:List.of("daily","vehicles")) {
            var first=ok(route,"tree","");double before=hits();var second=ok(route,"tree","");
            assertEquals(first.path("data"),second.path("data"));assertEquals(before+1,hits());
            assertNotEquals(first.path("meta").get("read_transaction_started_at"),second.path("meta").get("read_transaction_started_at"));
            var own=ok(route,"self","");assertNotEquals(first.path("data"),own.path("data"));
            assertEquals(first.path("data"),ok(route,"global","").path("data"));
        }
        // A warm hit must skip the expensive report tables, rather than count a Redis hit then query again.
        try(var connection=jdbc.getDataSource().getConnection()) {
            connection.setAutoCommit(false);
            try(var statement=connection.createStatement()) {
                statement.execute("LOCK rpt.telemetry_daily_snapshot IN ACCESS EXCLUSIVE MODE");
                for(String route:List.of("daily","vehicles")) ok(route,"tree","");
            } finally {connection.rollback();}
        }
        jdbc.update("UPDATE authz.user_role_assignment SET active=false,revoked_at=clock_timestamp() WHERE user_account_id=7005");
        for(String route:List.of("daily","vehicles")) assertEquals(HttpStatus.FORBIDDEN,read(route,"tree","").getStatusCode());
    }
    @Test void committedLedgerChangesInvalidateBothRoutesAndCursorWithoutJobLogChanges() throws Exception {
        String cursor=cursor();var first=ok("daily","self","");ok("vehicles","self","");
        var lifecycle=first.path("meta").get("source_versions");assertEquals(2,first.path("meta").get("revision").asLong());
        assertEquals(1,first.path("meta").path("source_revisions").get(TEL).asLong());
        tx.executeWithoutResult(status->{jdbc.update("UPDATE rpt.telemetry_daily_snapshot SET soh_pct_last=10 WHERE vehicle_id=4000000001 AND revision=2");bump(TEL);});
        var next=ok("daily","self","");assertEquals(50,next.path("data").get("avg_soh_pct").asDouble());
        assertEquals(3,next.path("meta").get("revision").asLong());assertEquals(lifecycle,next.path("meta").get("source_versions"));
        assertEquals(jdbc.queryForObject("SELECT committed_at FROM ops.dataset_revision WHERE dataset=?",Timestamp.class,TEL).toInstant(),Instant.parse(next.path("meta").get("data_as_of").asText()));
        assertEquals(10,ok("vehicles","self","").path("data").get(0).get("soh_pct_last").asDouble());
        assertEquals(HttpStatus.UNPROCESSABLE_ENTITY,read("vehicles","tree","&cursor="+cursor).getStatusCode());
        cursor=cursor();String old=cursor;
        tx.executeWithoutResult(status->{jdbc.update("DELETE FROM rpt.vehicle_daily_snapshot WHERE vehicle_id=4000000001");bump(JobNames.FLEET_VEHICLE_SNAPSHOT);});
        assertEquals(HttpStatus.UNPROCESSABLE_ENTITY,read("vehicles","tree","&cursor="+old).getStatusCode());
        assertEquals(5,ok("daily","self","").path("data").get("vehicles_total").asLong());
    }
    @Test void rollbackKeepsMetadataCursorAndCachedRowsAndRunningJobsBypassCache() throws Exception {
        String cursor=cursor();var first=ok("daily","tree","");
        tx.executeWithoutResult(status->{jdbc.update("UPDATE rpt.telemetry_daily_snapshot SET soh_pct_last=1");bump(TEL);status.setRollbackOnly();});
        assertEquals(1,revision(TEL));assertEquals(first.path("data"),ok("daily","tree","").path("data"));
        assertEquals(HttpStatus.OK,read("vehicles","tree","&cursor="+cursor).getStatusCode());
        jdbc.update("INSERT INTO ops.job_run_log(job_name,target_date,status) VALUES (?,?,'RUNNING')",TEL,DAY);
        double before=hits();assertTrue(ok("daily","tree","").path("meta").get("rebuilding").asBoolean());assertEquals(before,hits());
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE,read("vehicles","tree","").getStatusCode());
    }
    @Test void cachedPaginationSeparatesStatusSizeAndAfterIdAndCorruptJsonFallsBack() throws Exception {
        var first=ok("vehicles","tree","&data_status=MISSING&page_size=1");
        var next=ok("vehicles","tree","&data_status=MISSING&page_size=1&cursor="+first.path("meta").get("next_cursor").asText());
        assertNotEquals(first.path("data"),next.path("data"));assertEquals(next.path("data"),ok("vehicles","tree","&data_status=MISSING&page_size=1&cursor="+first.path("meta").get("next_cursor").asText()).path("data"));
        assertEquals(4,ok("vehicles","tree","&data_status=MISSING&page_size=200").path("data").size());
        assertEquals(8,ok("vehicles","tree","&page_size=200").path("data").size());
        for(String route:List.of("daily","vehicles")) {
            var expected=ok(route,"tree","").path("data");
            for(String key:redis.keys("report:"+TEL+":telemetry-v1|"+route+"*")) redis.opsForValue().set(key,"{broken");
            assertEquals(expected,ok(route,"tree","").path("data"));
        }
    }
    @Test void redisOutageFallsBack200AndRecoveryDoesNotReturnPreCorrectionCache() throws Exception {
        var baseline=ok("daily","self","");ok("vehicles","self","");var docker=REDIS.getDockerClient();
        docker.pauseContainerCmd(REDIS.getContainerId()).exec();
        long start=System.nanoTime();
        try {
            tx.executeWithoutResult(status->{jdbc.update("UPDATE rpt.telemetry_daily_snapshot SET soh_pct_last=10 WHERE vehicle_id=4000000001 AND revision=2");bump(TEL);});
            assertNotEquals(baseline.path("data"),ok("daily","self","").path("data"));
            assertEquals(10,ok("vehicles","self","").path("data").get(0).get("soh_pct_last").asDouble());
        } finally {docker.unpauseContainerCmd(REDIS.getContainerId()).exec();}
        assertTrue(Duration.ofNanos(System.nanoTime()-start).compareTo(Duration.ofSeconds(5))<0);
        assertEquals(50,ok("daily","self","").path("data").get("avg_soh_pct").asDouble());
        double before=hits();ok("daily","self","");assertEquals(before+1,hits());
    }
    private void event(int soh) {
        jdbc.update("INSERT INTO ops.ingest_event(event_id,occurred_at,event_type,tenant_path,payload) VALUES (?,?,'telemetry.ping',?::ltree,?::jsonb)",
                UUID.randomUUID(),Timestamp.from(DAY.atTime(23,59).atZone(ZoneId.of("Asia/Ho_Chi_Minh")).toInstant()),NODE,
                "{\"vehicle_id\":4000000001,\"odometer\":100,\"soh\":"+soh+",\"cell_temp_max\":30}");
    }
    @Test void snapshotRollupReplayAndOuterRollbackTrackBuildsWithoutChangingVehicleRevisionOnNoOp() {
        event(65);assertEquals(1,snapshots.buildSnapshot(DAY));assertEquals(2,revision(TEL));
        assertEquals(0,snapshots.buildSnapshot(DAY));assertEquals(3,revision(TEL));
        assertEquals(3,jdbc.queryForObject("SELECT max(revision) FROM rpt.telemetry_daily_snapshot WHERE vehicle_id=4000000001",Integer.class));
        assertTrue(rollups.buildRollup(DAY)>0);assertEquals(1,revision(ROLLUP));
        tx.executeWithoutResult(status->{snapshots.buildSnapshot(DAY);rollups.buildRollup(DAY);status.setRollbackOnly();});
        assertEquals(3,revision(TEL));assertEquals(1,revision(ROLLUP));
    }
    @Test void ledgerFailureRollsBackSnapshotAndRollupData() {
        event(65);
        jdbc.execute("CREATE FUNCTION ops.reject_telemetry_ledger() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN RAISE EXCEPTION 'ledger unavailable'; END $$");
        jdbc.execute("CREATE TRIGGER reject_telemetry_ledger BEFORE INSERT OR UPDATE ON ops.dataset_revision FOR EACH ROW EXECUTE FUNCTION ops.reject_telemetry_ledger()");
        try {
            assertThrows(RuntimeException.class,()->snapshots.buildSnapshot(DAY));assertEquals(1,revision(TEL));
            assertEquals(2,jdbc.queryForObject("SELECT max(revision) FROM rpt.telemetry_daily_snapshot WHERE vehicle_id=4000000001",Integer.class));
            assertThrows(RuntimeException.class,()->rollups.buildRollup(DAY));assertEquals(0,revision(ROLLUP));
            assertEquals(0,jdbc.queryForObject("SELECT count(*) FROM rpt.telemetry_daily_rollup",Integer.class));
        } finally {jdbc.execute("DROP TRIGGER reject_telemetry_ledger ON ops.dataset_revision");jdbc.execute("DROP FUNCTION ops.reject_telemetry_ledger()");}
    }
    @Test void concurrentSnapshotRebuildsKeepOneVehicleRevisionAndTwoBuildRevisions() throws Exception {
        event(65);var pool=Executors.newFixedThreadPool(2);
        try {
            var a=pool.submit(()->new PostgresTelemetrySnapshotRepositoryAdapter(jdbc).executeSnapshot(DAY,null));
            var b=pool.submit(()->new PostgresTelemetrySnapshotRepositoryAdapter(jdbc).executeSnapshot(DAY,null));
            assertEquals(1,a.get(10,TimeUnit.SECONDS)+b.get(10,TimeUnit.SECONDS));assertEquals(3,revision(TEL));
        } finally {pool.shutdownNow();}
    }
    @Test void timeoutDoesNotPopulateCacheAndNextSuccessfulRequestRecovers() throws Exception {
        try(var connection=jdbc.getDataSource().getConnection()) {
            connection.setAutoCommit(false);
            try(var statement=connection.createStatement()) {
                statement.execute("LOCK rpt.telemetry_daily_snapshot IN ACCESS EXCLUSIVE MODE");
                assertEquals(HttpStatus.SERVICE_UNAVAILABLE,read("daily","tree","").getStatusCode());
                assertTrue(redis.keys("report:"+TEL+":*").isEmpty());
            } finally {connection.rollback();}
        }
        ok("daily","tree","");double before=hits();ok("daily","tree","");assertEquals(before+1,hits());
    }
    @Test void untrackedSeedSourcesDoNotCacheOrInventCommittedMetadata() throws Exception {
        jdbc.update("DELETE FROM ops.dataset_revision WHERE dataset IN (?,?)",TEL,JobNames.FLEET_VEHICLE_SNAPSHOT);
        for(String route:List.of("daily","vehicles")) {
            double before=hits();var result=ok(route,"tree","");ok(route,"tree","");assertEquals(before,hits());
            assertEquals(0,result.path("meta").get("revision").asLong());assertTrue(result.path("meta").get("data_as_of").isNull());
        }
        assertTrue(redis.keys("report:"+TEL+":*").isEmpty());
    }
}

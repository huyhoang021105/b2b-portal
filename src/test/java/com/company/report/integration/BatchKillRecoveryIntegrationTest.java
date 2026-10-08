package com.company.report.integration;

import com.github.dockerjava.api.model.ExposedPort;
import com.github.dockerjava.api.model.Network.Ipam;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.containers.*;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.utility.MountableFile;
import java.net.URI;
import java.net.http.*;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.BooleanSupplier;
import static org.junit.jupiter.api.Assertions.*;

class BatchKillRecoveryIntegrationTest {
    private static final LocalDate DAY=LocalDate.of(2026,9,22);
    private static final HttpClient HTTP=HttpClient.newHttpClient();
    private static void await(BooleanSupplier condition,int seconds) throws Exception {
        long end=System.nanoTime()+TimeUnit.SECONDS.toNanos(seconds);
        while (!condition.getAsBoolean()) { if (System.nanoTime()>end) fail("batch marker timed out"); Thread.sleep(100); }
    }
    private static URI url(GenericContainer<?> app,String path) {
        var bindings=app.getDockerClient().inspectContainerCmd(app.getContainerId()).exec()
                .getNetworkSettings().getPorts().getBindings().get(ExposedPort.tcp(8080));
        return URI.create("http://"+app.getHost()+":"+bindings[0].getHostPortSpec()+path);
    }
    private static HttpRequest command(GenericContainer<?> app,String token,String key,String from) {
        return HttpRequest.newBuilder(url(app,"/internal/jobs/pipeline/backfill")).timeout(Duration.ofSeconds(35))
                .header("Authorization","Bearer "+token).header("Idempotency-Key",key).header("Content-Type","application/json")
                .POST(HttpRequest.BodyPublishers.ofString("{\"from\":\""+from+"\",\"to\":\""+DAY+"\"}")).build();
    }
    private static String business(JdbcTemplate jdbc) {
        var tables=List.of("vehicle_daily_snapshot","fleet_daily_rollup","telemetry_daily_snapshot",
                "telemetry_daily_rollup","org_daily_snapshot","user_daily_snapshot");
        var states=new LinkedHashMap<String,Object>();
        for (String table:tables) states.put(table,jdbc.queryForList("SELECT (to_jsonb(t)-ARRAY['id','job_run_id','created_at','updated_at'])::text AS state FROM rpt."+table+" t ORDER BY state"));
        try { return MockFleetEvents.JSON.writeValueAsString(states); }
        catch (Exception ex) { throw new IllegalStateException(ex); }
    }
    @Test void killAtFortyPercentRollsBackAndSameCommandResumesWithoutRepeatingCommittedSteps() throws Exception {
        Path artifacts=Path.of(System.getenv().getOrDefault("J2_ARTIFACT_DIR","/tmp/j2-w4-artifacts"));
        Files.createDirectories(artifacts);
        String token=UUID.randomUUID().toString();
        try (Network network=Network.builder().createNetworkCmdModifier(cmd -> cmd.withIpam(new Ipam()
                    .withConfig(new Ipam.Config().withSubnet(System.getenv().getOrDefault("W4_BATCH_TEST_SUBNET","169.254.108.0/24"))))).build();
             var postgres=new PostgreSQLContainer<>("postgres:15-alpine").withNetwork(network).withNetworkAliases("postgres")
                    .withDatabaseName("batch_kill").withUsername("b2b_portal").withPassword("test");
             var app=new GenericContainer<>("eclipse-temurin:17-jre").withNetwork(network).withExposedPorts(8080)
                    .withCopyFileToContainer(MountableFile.forHostPath(Path.of("build/libs/report-service-0.0.1-SNAPSHOT.jar")),"/app.jar")
                    .withEnv("DB_HOST","postgres").withEnv("DB_NAME","batch_kill").withEnv("DB_USER","b2b_portal").withEnv("DB_PASSWORD","test")
                    .withEnv("BACKFILL_TOKEN",token).withEnv("JOBS_REPLAY_ENABLED","true")
                    .withEnv("JOBS_LOCK_MAXIMUM","PT20S").withEnv("JOBS_LOCK_MINIMUM","PT0S")
                    .withCommand("java","-Xmx192m","-jar","/app.jar")
                    .waitingFor(Wait.forHttp("/health/ready").forPort(8080).withStartupTimeout(Duration.ofSeconds(90)))) {
            postgres.start(); JdbcTemplate jdbc=MockFleetEvents.migrate(postgres);
            for (int vehicle=1001;vehicle<=1010;vehicle++) {
                jdbc.update("""
                        INSERT INTO ops.ingest_event(event_id,occurred_at,event_type,tenant_path,payload)
                        VALUES (?,'2026-09-21T08:00:00+07','vehicle.state.changed','vn.xanh_ha_noi.cau_giay',
                            jsonb_build_object('vehicle_id',?,'vin',?,'status','OPERATIONAL','sync_status','LINKED'))
                        """,UUID.randomUUID(),vehicle,"BATCH-"+vehicle);
                for (LocalDate day:List.of(DAY.minusDays(1),DAY)) jdbc.update("""
                        INSERT INTO ops.ingest_event(event_id,occurred_at,event_type,tenant_path,payload)
                        VALUES (?,?::timestamptz,'telemetry.ping','vn.xanh_ha_noi.cau_giay',
                            jsonb_build_object('vehicle_id',?,'soh',90,'cell_temp_max',35,'distance_km',10))
                        """,UUID.randomUUID(),day+"T09:00:00+07:00",vehicle);
            }
            app.start();
            assertEquals(200,HTTP.send(command(app,token,"baseline",DAY.minusDays(1).toString()),HttpResponse.BodyHandlers.ofString()).statusCode());
            var previous=jdbc.queryForList("SELECT * FROM rpt.vehicle_daily_snapshot WHERE snapshot_date=? ORDER BY vehicle_id",DAY.minusDays(1));
            var original=jdbc.queryForList("SELECT * FROM rpt.vehicle_daily_snapshot WHERE snapshot_date=? ORDER BY vehicle_id",DAY);
            assertEquals(10,original.size());
            jdbc.update("""
                    INSERT INTO ops.ingest_event(event_id,occurred_at,event_type,tenant_path,payload)
                    VALUES (?,'2026-09-22T10:00:00+07','vehicle.state.changed','vn.xanh_ha_noi.cau_giay',
                        '{"vehicle_id":1001,"vin":"BATCH-1001","status":"MAINTENANCE","sync_status":"LINKED"}')
                    """,UUID.randomUUID());
            jdbc.execute("CREATE SEQUENCE ops.batch_progress START 1");
            // A sequence is visible outside the transaction; AFTER INSERT proves four rows were written.
            jdbc.execute("""
                    CREATE FUNCTION ops.pause_batch() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN
                        IF nextval('ops.batch_progress')=4 THEN PERFORM pg_advisory_xact_lock(8042,1); END IF;
                        RETURN NEW; END $$
                    """);
            jdbc.execute("CREATE TRIGGER pause_batch AFTER INSERT ON rpt.vehicle_daily_snapshot FOR EACH ROW EXECUTE FUNCTION ops.pause_batch()");
            UUID operation, dataRun; List<UUID> committed;
            Instant killed;
            try (var blocker=jdbc.getDataSource().getConnection()) {
                blocker.createStatement().execute("SELECT pg_advisory_lock(8042,1)");
                var interrupted=HTTP.sendAsync(command(app,token,"kill40",DAY.toString()),HttpResponse.BodyHandlers.ofString());
                await(() -> jdbc.queryForObject("SELECT last_value FROM ops.batch_progress",Long.class)==4L,8);
                operation=jdbc.queryForObject("SELECT run_id FROM ops.job_run_log WHERE job_name='backfill_operation' AND metadata->>'request_id'='kill40'",UUID.class);
                dataRun=jdbc.queryForObject("SELECT run_id FROM ops.job_run_log WHERE job_name='fleet_vehicle_snapshot' AND status='RUNNING'",UUID.class);
                committed=jdbc.queryForList("SELECT run_id FROM ops.job_run_log WHERE job_name='backfill_step' AND status='SUCCESS' AND metadata->>'operation_id'=?",UUID.class,operation.toString());
                assertEquals(1,committed.size());
                assertEquals(original,jdbc.queryForList("SELECT * FROM rpt.vehicle_daily_snapshot WHERE snapshot_date=? ORDER BY vehicle_id",DAY));
                killed=Instant.now(); app.getDockerClient().killContainerCmd(app.getContainerId()).withSignal("KILL").exec();
                assertFalse(app.getDockerClient().inspectContainerCmd(app.getContainerId()).exec().getState().getRunning());
                interrupted.cancel(true);
            }
            await(() -> !jdbc.queryForObject("SELECT EXISTS(SELECT 1 FROM pg_locks WHERE relation='rpt.vehicle_daily_snapshot'::regclass AND mode='RowExclusiveLock')",Boolean.class),8);
            assertEquals(original,jdbc.queryForList("SELECT * FROM rpt.vehicle_daily_snapshot WHERE snapshot_date=? ORDER BY vehicle_id",DAY));
            jdbc.execute("DROP TRIGGER pause_batch ON rpt.vehicle_daily_snapshot");
            jdbc.execute("DROP FUNCTION ops.pause_batch()");
            app.getDockerClient().startContainerCmd(app.getContainerId()).exec();
            await(() -> { try { return HTTP.send(HttpRequest.newBuilder(url(app,"/health/ready")).timeout(Duration.ofSeconds(1)).GET().build(),HttpResponse.BodyHandlers.discarding()).statusCode()==200; }
                catch (Exception ex) { return false; } },60);
            await(() -> jdbc.queryForObject("SELECT lock_until <= (clock_timestamp() AT TIME ZONE 'UTC') FROM ops.shedlock WHERE name='report-write-pipeline'",Boolean.class),30);
            var recovered=HTTP.send(command(app,token,"kill40",DAY.toString()),HttpResponse.BodyHandlers.ofString());
            assertEquals(200,recovered.statusCode(),recovered.body());
            assertTrue(recovered.body().contains(operation.toString()));
            assertEquals("FAILED",jdbc.queryForObject("SELECT status FROM ops.job_run_log WHERE run_id=?",String.class,dataRun));
            assertTrue(jdbc.queryForObject("SELECT error_message FROM ops.job_run_log WHERE run_id=?",String.class,dataRun).startsWith("recovery:"));
            assertEquals(previous,jdbc.queryForList("SELECT * FROM rpt.vehicle_daily_snapshot WHERE snapshot_date=? ORDER BY vehicle_id",DAY.minusDays(1)));
            for (UUID step:committed) assertEquals("SUCCESS",jdbc.queryForObject("SELECT status FROM ops.job_run_log WHERE run_id=?",String.class,step));
            assertEquals(1,jdbc.queryForObject("SELECT count(*) FROM ops.job_run_log WHERE job_name='backfill_step' AND metadata->>'operation_id'=? AND metadata->>'step'='dim_tenant_refresh'",Integer.class,operation.toString()));
            assertEquals(1,jdbc.queryForObject("SELECT maintenance_count FROM rpt.fleet_daily_rollup WHERE snapshot_date=? AND scope_path='vn'",Integer.class,DAY));
            assertEquals(10,jdbc.queryForObject("SELECT vehicles_reporting FROM rpt.telemetry_daily_rollup WHERE snapshot_date=? AND scope_path='vn'",Integer.class,DAY));
            String expected=business(jdbc);
            assertEquals(recovered.body(),HTTP.send(command(app,token,"kill40",DAY.toString()),HttpResponse.BodyHandlers.ofString()).body());
            assertEquals(200,HTTP.send(command(app,token,"clean",DAY.toString()),HttpResponse.BodyHandlers.ofString()).statusCode());
            assertEquals(expected,business(jdbc));
            assertEquals(0,jdbc.queryForObject("SELECT count(*) FROM rpt.vehicle_daily_snapshot s LEFT JOIN ops.job_run_log l ON s.job_run_id=l.run_id WHERE l.status IS DISTINCT FROM 'SUCCESS'",Integer.class));
            var evidence=new LinkedHashMap<String,Object>();
            evidence.put("app_container_id",app.getContainerId()); evidence.put("postgres_container_id",postgres.getContainerId());
            evidence.put("marker_rows",4); evidence.put("total_rows",10); evidence.put("killed_at",killed.toString());
            evidence.put("operation_id",operation); evidence.put("abandoned_data_run",dataRun); evidence.put("committed_steps_preserved",committed);
            evidence.put("rollback_preserved_original_day",true); evidence.put("previous_day_lineage_unchanged",true);
            evidence.put("same_command_resumed",true); evidence.put("matches_clean_business_results",true); evidence.put("lineage_mismatches",0);
            evidence.put("run_log",jdbc.queryForList("SELECT run_id,job_name,target_date,status,error_message,metadata::text FROM ops.job_run_log ORDER BY started_at"));
            MockFleetEvents.JSON.writerWithDefaultPrettyPrinter().writeValue(artifacts.resolve("batch-kill-recovery.json").toFile(),evidence);
            Files.writeString(artifacts.resolve("batch-kill-app.log"),app.getLogs());
        }
    }
}

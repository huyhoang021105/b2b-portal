package com.company.report.integration;

import com.github.dockerjava.api.model.ExposedPort;
import com.github.dockerjava.api.model.PortBinding;
import com.github.dockerjava.api.model.Ports;
import org.junit.jupiter.api.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.junit.jupiter.*;
import org.testcontainers.utility.MountableFile;
import java.net.*;
import java.net.http.*;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.BooleanSupplier;
import static org.junit.jupiter.api.Assertions.*;

@Testcontainers
class B1OutageIntegrationTest {
    private static final String NETWORK=System.getenv().getOrDefault("W4_TEST_NETWORK","bridge");
    @Container static final PostgreSQLContainer<?> POSTGRES=new PostgreSQLContainer<>("postgres:15-alpine")
            .withUsername("b2b_portal").withPassword("test").withDatabaseName("b1_outage").withNetworkMode(NETWORK);
    private static final HttpClient HTTP=HttpClient.newHttpClient();
    private static void await(BooleanSupplier condition,int seconds) throws Exception {
        long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(seconds);
        while (!condition.getAsBoolean()) { if (System.nanoTime()>deadline) fail("test marker timed out"); Thread.sleep(100); }
    }
    @Test void killAndRestartOnlyIngestEndpointThenDrainAndReconcileManifestWithDatabase() throws Exception {
        JdbcTemplate jdbc=MockFleetEvents.migrate(POSTGRES);
        String host=POSTGRES.getContainerInfo().getNetworkSettings().getNetworks().get(NETWORK).getIpAddress();
        int port;
        try (var socket=new java.net.ServerSocket(0)) { port=socket.getLocalPort(); }
        Path artifacts=Path.of(System.getenv().getOrDefault("J2_ARTIFACT_DIR","/tmp/j2-w4-artifacts"));
        Files.createDirectories(artifacts);
        String run="outage-"+UUID.randomUUID();
        var app=new GenericContainer<>("eclipse-temurin:17-jre").withNetworkMode(NETWORK).withExposedPorts(8080)
                .withCreateContainerCmdModifier(cmd -> cmd.getHostConfig().withPortBindings(new PortBinding(Ports.Binding.bindIpAndPort("127.0.0.1",port),ExposedPort.tcp(8080))))
                .withCopyFileToContainer(MountableFile.forHostPath(Path.of("build/libs/report-service-0.0.1-SNAPSHOT.jar")),"/app.jar")
                .withEnv("DB_HOST",host).withEnv("DB_NAME","b1_outage").withEnv("DB_USER","b2b_portal").withEnv("DB_PASSWORD","test")
                .withCommand("java","-Xmx192m","-jar","/app.jar")
                .waitingFor(Wait.forHttp("/health/ready").forPort(8080).withStartupTimeout(Duration.ofSeconds(90)));
        Process client=null;
        try {
            app.start();
            String url="http://127.0.0.1:"+port;
            Path result=artifacts.resolve("result-client.json"),log=artifacts.resolve("client-outage.log");
            client=new ProcessBuilder("python3","-u","client-generator/client_generator.py","--mode","bench",
                    "--duration","60","--drain-budget","120","--max-attempts","1","--run-id",run,"--client-id","outage",
                    "--url",url+"/api/v1/events","--result-file",result.toString()).redirectErrorStream(true).redirectOutput(log.toFile()).start();
            await(() -> jdbc.queryForObject("SELECT count(*) FROM ops.ingest_event WHERE payload->>'bench_run'=?",Integer.class,run)>10,15);
            Instant killed=Instant.now();
            app.getDockerClient().killContainerCmd(app.getContainerId()).withSignal("KILL").exec();
            Thread.sleep(3000);
            assertFalse(app.getDockerClient().inspectContainerCmd(app.getContainerId()).exec().getState().getRunning());
            Instant restarted=Instant.now();
            app.getDockerClient().startContainerCmd(app.getContainerId()).exec();
            await(() -> {
                try { return HTTP.send(HttpRequest.newBuilder(URI.create(url+"/health/ready")).timeout(Duration.ofSeconds(1)).GET().build(),HttpResponse.BodyHandlers.discarding()).statusCode()==200; }
                catch (Exception ex) { return false; }
            },60);
            Instant ready=Instant.now();
            assertTrue(client.waitFor(190,TimeUnit.SECONDS)); assertEquals(0,client.exitValue(),Files.readString(log));
            var delivered=jdbc.queryForList("SELECT event_id::text FROM ops.ingest_event WHERE payload->>'bench_run'=? ORDER BY event_id",String.class,run);
            Path ids=artifacts.resolve("database-ids.json");
            MockFleetEvents.JSON.writeValue(ids.toFile(),Map.of("outage",delivered));
            String reconcile="import sys,json;sys.path.insert(0,'bench');import aggregate_b1 as a;r=json.load(open(sys.argv[1]));s=a.summarize(r['run_id'],[r],json.load(open(sys.argv[2])));json.dump(s,open(sys.argv[3],'w'),indent=2);sys.exit(0 if s['status']=='PASS' and r['pending_count']==0 else 1)";
            Path summary=artifacts.resolve("result-w4.json");
            var check=new ProcessBuilder("python3","-c",reconcile,result.toString(),ids.toString(),summary.toString()).inheritIO().start();
            assertTrue(check.waitFor(10,TimeUnit.SECONDS)); assertEquals(0,check.exitValue());
            var clientResult=MockFleetEvents.JSON.readTree(result.toFile());
            assertTrue(clientResult.get("total_requests").asInt()>clientResult.get("total_events").asInt(),"must observe retry attempts during outage");
            var evidence=new LinkedHashMap<String,Object>();
            evidence.put("topology","one ingest endpoint, no healthy replica during outage; isolated Testcontainers DB/network");
            evidence.put("app_container_id",app.getContainerId()); evidence.put("postgres_container_id",POSTGRES.getContainerId());
            evidence.put("killed_at",killed.toString()); evidence.put("restarted_at",restarted.toString()); evidence.put("ready_at",ready.toString());
            evidence.put("ingest_recovery_seconds",Duration.between(killed,ready).toMillis()/1000.0); evidence.put("run_id",run);
            evidence.put("reconciliation",MockFleetEvents.JSON.readTree(summary.toFile()));
            MockFleetEvents.JSON.writerWithDefaultPrettyPrinter().writeValue(artifacts.resolve("outage-evidence.json").toFile(),evidence);
        } finally {
            if (client!=null && client.isAlive()) client.destroyForcibly();
            if (app.getContainerId()!=null) { Files.writeString(artifacts.resolve("app-outage.log"),app.getLogs()); app.stop(); }
        }
    }
}

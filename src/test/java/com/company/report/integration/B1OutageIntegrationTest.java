package com.company.report.integration;

import com.github.dockerjava.api.model.ExposedPort;
import com.github.dockerjava.api.model.Network.Ipam;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.Network;
import org.testcontainers.containers.PostgreSQLContainer;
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

class B1OutageIntegrationTest {
    private static final HttpClient HTTP=HttpClient.newHttpClient();
    private static void await(BooleanSupplier condition,int seconds) throws Exception {
        long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(seconds);
        while (!condition.getAsBoolean()) { if (System.nanoTime()>deadline) fail("test marker timed out"); Thread.sleep(100); }
    }
    private static URI readiness(GenericContainer<?> app) {
        // Docker may assign a new published port after restart; its host can be a remote DinD service.
        var bindings=app.getDockerClient().inspectContainerCmd(app.getContainerId()).exec()
                .getNetworkSettings().getPorts().getBindings().get(ExposedPort.tcp(8080));
        return URI.create("http://"+app.getHost()+":"+bindings[0].getHostPortSpec()+"/health/ready");
    }
    @ParameterizedTest(name = "outage={0}") @ValueSource(booleans = {false,true})
    void deliverThenDrainAndReconcileManifestWithDatabase(boolean outage) throws Exception {
        String mode=outage ? "outage" : "steady_state";
        Path artifacts=Path.of(System.getenv().getOrDefault("J2_ARTIFACT_DIR","/tmp/j2-w4-artifacts")).resolve(mode);
        Files.createDirectories(artifacts);
        String run=mode+"-"+UUID.randomUUID();
        // All tools and data are copied through Docker APIs, including on runners without Python.
        try (Network network=Network.builder().createNetworkCmdModifier(cmd -> cmd.withIpam(new Ipam()
                    .withConfig(new Ipam.Config().withSubnet(System.getenv().getOrDefault("W4_B1_TEST_SUBNET","169.254.105.0/24"))))).build();
             var postgres=new PostgreSQLContainer<>("postgres:15-alpine").withNetwork(network).withNetworkAliases("postgres")
                    .withUsername("b2b_portal").withPassword("test").withDatabaseName("b1_outage");
             var app=new GenericContainer<>("eclipse-temurin:17-jre").withNetwork(network).withNetworkAliases("ingest").withExposedPorts(8080)
                    .withCopyFileToContainer(MountableFile.forHostPath(Path.of("build/libs/report-service-0.0.1-SNAPSHOT.jar")),"/app.jar")
                    .withEnv("DB_HOST","postgres").withEnv("DB_NAME","b1_outage").withEnv("DB_USER","b2b_portal").withEnv("DB_PASSWORD","test")
                    .withCommand("java","-Xmx192m","-jar","/app.jar")
                    .waitingFor(Wait.forHttp("/health/ready").forPort(8080).withStartupTimeout(Duration.ofSeconds(90)));
             var client=new GenericContainer<>("python:3.12-alpine").withNetwork(network).withWorkingDirectory("/work")
                    .withCopyFileToContainer(MountableFile.forHostPath(Path.of("client-generator/client_generator.py")),"/work/client_generator.py")
                    .withCopyFileToContainer(MountableFile.forHostPath(Path.of("client-generator/fleet_generator.py")),"/work/fleet_generator.py")
                    .withCopyFileToContainer(MountableFile.forHostPath(Path.of("bench/aggregate_b1.py")),"/work/aggregate_b1.py")
                    .withCommand("sleep","600").waitingFor(Wait.forSuccessfulCommand("python3 --version"))) {
            postgres.start();
            JdbcTemplate jdbc=MockFleetEvents.migrate(postgres);
            var worker=Executors.newSingleThreadExecutor();
            Future<org.testcontainers.containers.Container.ExecResult> delivery=null;
            try {
                app.start(); client.start();
                delivery=worker.submit(() -> client.execInContainer("python3","-u","client_generator.py","--mode","bench",
                        "--duration","60","--drain-budget","120","--max-attempts","1","--run-id",run,"--client-id","outage",
                        "--url","http://ingest:8080/api/v1/events","--result-file","/work/result-client.json"));
                await(() -> jdbc.queryForObject("SELECT count(*) FROM ops.ingest_event WHERE payload->>'bench_run'=?",Integer.class,run)>10,15);
                Instant killed=Instant.now(), restarted=killed, ready=killed;
                if (outage) {
                app.getDockerClient().killContainerCmd(app.getContainerId()).withSignal("KILL").exec();
                Thread.sleep(3000);
                assertFalse(app.getDockerClient().inspectContainerCmd(app.getContainerId()).exec().getState().getRunning());
                restarted=Instant.now();
                app.getDockerClient().startContainerCmd(app.getContainerId()).exec();
                await(() -> {
                    try { return HTTP.send(HttpRequest.newBuilder(readiness(app)).timeout(Duration.ofSeconds(1)).GET().build(),HttpResponse.BodyHandlers.discarding()).statusCode()==200; }
                    catch (Exception ex) { return false; }
                },60);
                ready=Instant.now();
                }
                var finished=delivery.get(190,TimeUnit.SECONDS);
                Files.writeString(artifacts.resolve("client-outage.log"),finished.getStdout()+finished.getStderr());
                assertEquals(0,finished.getExitCode(),finished.getStderr());
                Path result=artifacts.resolve("result-client.json");
                client.copyFileFromContainer("/work/result-client.json",result.toString());
                var clientResult=MockFleetEvents.JSON.readTree(result.toFile());
                String manifest=clientResult.get("manifest_path").asText();
                client.copyFileFromContainer(manifest,artifacts.resolve(Path.of(manifest).getFileName()).toString());
                var delivered=jdbc.queryForList("SELECT event_id::text FROM ops.ingest_event WHERE payload->>'bench_run'=? ORDER BY event_id",String.class,run);
                Path ids=artifacts.resolve("database-ids.json");
                MockFleetEvents.JSON.writeValue(ids.toFile(),Map.of("outage",delivered));
                client.copyFileToContainer(MountableFile.forHostPath(ids),"/work/database-ids.json");
                String reconcile="import sys,json;import aggregate_b1 as a;r=json.load(open(sys.argv[1]));s=a.summarize(r['run_id'],[r],json.load(open(sys.argv[2])));json.dump(s,open(sys.argv[3],'w'),indent=2);sys.exit(0 if s['status']=='PASS' and r['pending_count']==0 else 1)";
                var check=client.execInContainer("python3","-c",reconcile,"/work/result-client.json","/work/database-ids.json","/work/result-w4.json");
                assertEquals(0,check.getExitCode(),check.getStdout()+check.getStderr());
                Path summary=artifacts.resolve("result-w4.json");
                client.copyFileFromContainer("/work/result-w4.json",summary.toString());
                if (outage) assertTrue(clientResult.get("total_requests").asInt()>clientResult.get("total_events").asInt(),"must observe retry attempts during outage");
                var evidence=new LinkedHashMap<String,Object>();
                evidence.put("topology",outage ? "one ingest endpoint, no healthy replica during outage; isolated Docker network" : "one ingest endpoint, no forced outage; isolated Docker network");
                evidence.put("app_container_id",app.getContainerId()); evidence.put("postgres_container_id",postgres.getContainerId());
                evidence.put("client_container_id",client.getContainerId());
                evidence.put("mode",mode); evidence.put("clients",1); evidence.put("replicas",1);
                evidence.put("killed_at",outage ? killed.toString() : null); evidence.put("restarted_at",outage ? restarted.toString() : null); evidence.put("ready_at",outage ? ready.toString() : null);
                evidence.put("ingest_recovery_seconds",outage ? Duration.between(killed,ready).toMillis()/1000.0 : null); evidence.put("run_id",run);
                evidence.put("reconciliation",MockFleetEvents.JSON.readTree(summary.toFile()));
                MockFleetEvents.JSON.writerWithDefaultPrettyPrinter().writeValue(artifacts.resolve("outage-evidence.json").toFile(),evidence);
                Path combined=artifacts.getParent().resolve("result-w4.json");
                var report=outage && Files.exists(combined) ? (com.fasterxml.jackson.databind.node.ObjectNode)MockFleetEvents.JSON.readTree(combined.toFile())
                        : MockFleetEvents.JSON.createObjectNode();
                report.put("benchmark","B1"); report.put("latency_kind","event_delivery_including_retries");
                report.set(mode,MockFleetEvents.JSON.valueToTree(evidence));
                MockFleetEvents.JSON.writerWithDefaultPrettyPrinter().writeValue(combined.toFile(),report);
            } finally {
                if (delivery!=null && !delivery.isDone()) delivery.cancel(true);
                worker.shutdownNow();
                if (app.getContainerId()!=null) Files.writeString(artifacts.resolve("app-outage.log"),app.getLogs());
            }
        }
    }
}

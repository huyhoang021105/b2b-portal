package com.company.report.bench;

import com.company.report.App;
import com.company.report.telemetry.adapter.out.*;
import com.company.report.shared.adapter.out.PostgresDatasetRevisionWriter;
import com.fasterxml.jackson.databind.*;
import io.micrometer.core.instrument.MeterRegistry;
import org.flywaydb.core.Flyway;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.web.servlet.context.ServletWebServerApplicationContext;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.*;
import java.net.*;
import java.net.http.*;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import java.security.MessageDigest;

/** Explicit Gradle benchmark task, never part of routine tests. Own containers; real HTTP and live ingest. */
public final class J2Week5Benchmark {
    private static final ObjectMapper JSON=new ObjectMapper().findAndRegisterModules();
    private static final HttpClient HTTP=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    private static final LocalDate CLOSED=LocalDate.parse("2026-09-22"),ACTIVE=LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh"));
    private static final int VEHICLES=Integer.parseInt(System.getenv().getOrDefault("W5_BENCH_VEHICLES","2000"));
    private static final int SAMPLES=Integer.parseInt(System.getenv().getOrDefault("W5_BENCH_SAMPLES","60"));
    private static final String SCOPE="vn.xanh_ha_noi";
    private J2Week5Benchmark() {}
    public static void main(String[] args) throws Exception {
        String network=System.getenv().getOrDefault("W4_TEST_NETWORK","bridge");
        if(VEHICLES<1 || VEHICLES>100000 || SAMPLES<20 || SAMPLES>1000)
            throw new IllegalArgumentException("vehicles must be 1..100000 and samples 20..1000");
        var report=new LinkedHashMap<String,Object>();
        var sourceHashes=new LinkedHashMap<String,String>();
        for(String file:List.of("build.gradle.kts","src/main/resources/application.yml",
                "src/main/java/com/company/report/telemetry/adapter/out/TelemetryViewRefresher.java",
                "src/main/java/com/company/report/telemetry/adapter/out/PostgresTelemetryDayQueryAdapter.java",
                "src/main/java/com/company/report/telemetry/adapter/out/PostgresTelemetryReportReader.java",
                "src/test/java/com/company/report/bench/J2Week5Benchmark.java"))
            sourceHashes.put(file,HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(Path.of(file)))));
        var revision=new ProcessBuilder("git","rev-parse","HEAD").start();
        String baseCommit=new String(revision.getInputStream().readAllBytes(),java.nio.charset.StandardCharsets.UTF_8).trim();
        if(revision.waitFor()!=0)throw new IllegalStateException("cannot identify benchmark base commit");
        report.put("code",Map.of("base_commit",baseCommit,"source_sha256",sourceHashes));
        report.put("machine",Map.of("cpus",Runtime.getRuntime().availableProcessors(),"os",System.getProperty("os.name"),"java",System.getProperty("java.version")));
        report.put("measured_at",Instant.now().toString());report.put("vehicles",VEHICLES);report.put("history_days",30);
        report.put("warmup_requests_per_phase",20);report.put("postgres_analyzed_before_measure",true);
        report.put("samples_per_phase",SAMPLES);report.put("closed_date",CLOSED.toString());report.put("active_date",ACTIVE.toString());
        report.put("method","real HTTP, sequential phases, same PostgreSQL; live HTTP ingest plus snapshot rebuild every 500ms");
        try(var db=new PostgreSQLContainer<>("postgres:15-alpine").withUsername("b2b_portal").withPassword("test").withNetworkMode(network);
            var redis=new GenericContainer<>("redis:7-alpine").withExposedPorts(6379).withNetworkMode(network)) {
            db.start();redis.start();
            Flyway.configure().dataSource(db.getJdbcUrl(),db.getUsername(),db.getPassword()).load().migrate();
            var jdbc=new JdbcTemplate(new DriverManagerDataSource(db.getJdbcUrl(),db.getUsername(),db.getPassword()));
            seed(jdbc);
            var view=new TelemetryViewRefresher(jdbc);long refreshStart=System.nanoTime();view.refresh();jdbc.execute("ANALYZE rpt.mv_telemetry_vehicle");
            report.put("initial_refresh_ms",(System.nanoTime()-refreshStart)/1e6);
            List<ConfigurableApplicationContext> contexts=new ArrayList<>();
            var pool=Executors.newFixedThreadPool(2);var running=new AtomicBoolean(true);
            var accepted=new AtomicInteger();var ingestErrors=new AtomicInteger();var rebuildErrors=new AtomicInteger();
            Set<String> ids=ConcurrentHashMap.newKeySet();List<Double> ingestLatency=Collections.synchronizedList(new ArrayList<>());
            Future<?> ingest=null,rebuild=null;
            try {
                for(String mode:List.of("A","B","C")) contexts.add(new SpringApplicationBuilder(App.class).run(
                    "--server.port=0","--spring.datasource.url="+db.getJdbcUrl(),"--spring.datasource.username="+db.getUsername(),
                    "--spring.datasource.password="+db.getPassword(),"--spring.flyway.enabled=false",
                    "--reports.api-tokens=benchmark:7005","--reports.cache.enabled="+mode.equals("B"),
                    "--reports.telemetry.materialized="+mode.equals("C"),"--spring.data.redis.host="+redis.getHost(),
                    "--spring.data.redis.port="+redis.getMappedPort(6379),"--jobs.scheduler.enabled=false",
                    "--alerts.evaluation.enabled=false","--logging.level.root=WARN","--logging.level.org.springframework=WARN"));
                String ingestUrl=url(contexts.get(0),"/api/v1/events");
                ingest=pool.submit(()->{
                    int seq=0;while(running.get()) {
                        String id=UUID.randomUUID().toString();Instant now=Instant.now();
                        var body=Map.of("event_id",id,"occurred_at",now.toString(),"event_type","telemetry.ping","tenant_path",SCOPE,
                            "payload",Map.of("vehicle_id",6000000000L+(seq++%VEHICLES)+1,"measurement_date",ACTIVE.toString(),
                                "odometer",1000+seq,"soh",90,"cell_temp_max",30));
                        try {
                            long start=System.nanoTime();var response=HTTP.send(HttpRequest.newBuilder(URI.create(ingestUrl)).timeout(Duration.ofSeconds(10))
                                .header("Content-Type","application/json").POST(HttpRequest.BodyPublishers.ofString(JSON.writeValueAsString(body))).build(),HttpResponse.BodyHandlers.ofString());
                            ingestLatency.add((System.nanoTime()-start)/1e6);
                            if(response.statusCode()==200){accepted.incrementAndGet();ids.add(id);}else ingestErrors.incrementAndGet();
                            Thread.sleep(20);
                        }catch(Exception ex){ingestErrors.incrementAndGet();if(ex instanceof InterruptedException){Thread.currentThread().interrupt();break;}}
                    }
                });
                rebuild=pool.submit(()->{
                    var writer=new PostgresTelemetrySnapshotRepositoryAdapter(jdbc);int n=0;
                    while(running.get()) try {
                        writer.executeSnapshot(ACTIVE,UUID.randomUUID());if(++n%6==0)view.refresh();Thread.sleep(500);
                    }catch(Exception ex){rebuildErrors.incrementAndGet();if(ex instanceof InterruptedException){Thread.currentThread().interrupt();break;}}
                });
                long startupDeadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(30);
                while(accepted.get()<3) {
                    if(System.nanoTime()>startupDeadline || ingestErrors.get()>10)throw new IllegalStateException("live ingest did not become ready");
                    Thread.sleep(50);
                }
                var phases=new LinkedHashMap<String,Object>();var hashes=new HashSet<String>();
                for(int i=0;i<contexts.size();i++) {
                    String mode=List.of("A","B","C").get(i);var context=contexts.get(i);
                    phases.put(mode+"_closed_cold",measure(context,CLOSED,1,accepted,hashes));
                    measure(context,CLOSED,20,accepted,hashes); // Untimed phase warmup, excluded from distributions.
                    phases.put(mode+"_closed_warm",measure(context,CLOSED,SAMPLES,accepted,hashes));
                    measure(context,ACTIVE,20,accepted,null);
                    phases.put(mode+"_active",measure(context,ACTIVE,SAMPLES,accepted,null));
                }
                if(hashes.size()!=1)throw new IllegalStateException("A/B/C closed-day data differ");
                report.put("closed_data_sha256",hashes.iterator().next());
                var b=contexts.get(1);redis.getDockerClient().pauseContainerCmd(redis.getContainerId()).exec();
                try {phases.put("B_redis_outage",measure(b,CLOSED,20,accepted,hashes));}
                finally {redis.getDockerClient().unpauseContainerCmd(redis.getContainerId()).exec();}
                // Pause is bounded to 5s by the adapter; ingest continues throughout recovery wait.
                Thread.sleep(5500);phases.put("B_redis_recovery",measure(b,CLOSED,20,accepted,hashes));
                report.put("phases",phases);
                var counters=new LinkedHashMap<String,Object>();
                for(String result:List.of("hit","miss","error","skipped")) {
                    var c=b.getBean(MeterRegistry.class).find("report.cache").tag("result",result).counter();
                    counters.put(result,c==null?0:c.count());
                }report.put("cache_counters",counters);
                running.set(false);ingest.get(15,TimeUnit.SECONDS);rebuild.get(60,TimeUnit.SECONDS);
                new PostgresTelemetrySnapshotRepositoryAdapter(jdbc).executeSnapshot(ACTIVE,UUID.randomUUID());view.refresh();
                var finalHashes=new HashSet<String>();
                for(var c:contexts) measure(c,ACTIVE,1,accepted,finalHashes);
                if(finalHashes.size()!=1)throw new IllegalStateException("A/B/C diverge after final rebuild");
                report.put("active_final_data_sha256",finalHashes.iterator().next());
                long stored=jdbc.queryForObject("SELECT count(*) FROM ops.ingest_event WHERE event_type='telemetry.ping'",Long.class);
                long unique=jdbc.queryForObject("SELECT count(DISTINCT event_id) FROM ops.ingest_event WHERE event_type='telemetry.ping'",Long.class);
                report.put("ingest",Map.of("accepted",accepted.get(),"errors",ingestErrors.get(),"stored",stored,"lost",accepted.get()-stored,
                    "duplicates",stored-unique,"pending",accepted.get()-stored,"rebuild_errors",rebuildErrors.get(),"latency_ms",percentiles(ingestLatency)));
                if(stored!=ids.size() || unique!=stored)throw new IllegalStateException("ingest reconciliation failed");
                report.put("limitations",List.of("sequential A/B/C, single machine; no production capacity claim",
                    "MV refresh copies all history; version mismatch falls back to raw",
                    "pending means accepted events missing from ingest_event after drain, not queue processing lag"));
                Path out=Path.of(System.getenv().getOrDefault("W5_BENCH_OUTPUT","build/w5-j2-benchmark.json"));Files.createDirectories(out.toAbsolutePath().getParent());
                JSON.writerWithDefaultPrettyPrinter().writeValue(out.toFile(),report);
            } finally {
                running.set(false);pool.shutdownNow();pool.awaitTermination(30,TimeUnit.SECONDS);
                for(int i=contexts.size()-1;i>=0;i--)contexts.get(i).close();
            }
        }
    }
    private static void seed(JdbcTemplate jdbc) {
        jdbc.update("UPDATE authz.user_role_assignment SET scope_node=?::ltree,scope_mode='SELF_AND_CHILDREN',active=true,revoked_at=NULL WHERE user_account_id=7005",SCOPE);
        jdbc.update("""
            INSERT INTO rpt.vehicle_daily_snapshot(snapshot_date,vehicle_id,country_code,owning_tenant_path,owning_tenant_id,
                vin,status,has_active_driver,unassigned_days,is_new,status_changed)
            SELECT d::date,6000000000+g,'vn',?::ltree,2,'BENCH-J2-'||g,'OPERATIONAL',false,0,false,false
            FROM generate_series(?::date-29,?::date,'1 day') d CROSS JOIN generate_series(1,?) g
            """,SCOPE,CLOSED,CLOSED,VEHICLES);
        jdbc.update("""
            INSERT INTO rpt.vehicle_daily_snapshot(snapshot_date,vehicle_id,country_code,owning_tenant_path,owning_tenant_id,
                vin,status,has_active_driver,unassigned_days,is_new,status_changed)
            SELECT ?::date,6000000000+g,'vn',?::ltree,2,'BENCH-J2-'||g,'OPERATIONAL',false,0,false,false
            FROM generate_series(1,?) g
            """,ACTIVE,SCOPE,VEHICLES);
        jdbc.update("""
            INSERT INTO rpt.telemetry_daily_snapshot(snapshot_date,vehicle_id,revision,owning_tenant_path,data_status,soh_pct_last,cell_temp_max_c,job_run_id)
            SELECT snapshot_date,vehicle_id,1,owning_tenant_path,CASE WHEN vehicle_id%10=0 THEN 'MISSING' ELSE 'COMPLETE' END,
                CASE WHEN vehicle_id%10=0 THEN NULL ELSE 90 END,30,gen_random_uuid()
            FROM rpt.vehicle_daily_snapshot
            """);
        new TransactionTemplate(new DataSourceTransactionManager(jdbc.getDataSource())).executeWithoutResult(s->{
            var writer=new PostgresDatasetRevisionWriter(jdbc);
            for(LocalDate day=CLOSED.minusDays(29);!day.isAfter(CLOSED);day=day.plusDays(1)) {
                writer.bump("fleet_vehicle_snapshot",day);writer.bump("telemetry_daily_snapshot",day);
            }writer.bump("fleet_vehicle_snapshot",ACTIVE);writer.bump("telemetry_daily_snapshot",ACTIVE);
        });
        jdbc.execute("ANALYZE rpt.vehicle_daily_snapshot");
        jdbc.execute("ANALYZE rpt.telemetry_daily_snapshot");
        jdbc.execute("ANALYZE ops.dataset_revision");
    }
    private static String url(ConfigurableApplicationContext c,String path) {
        return "http://127.0.0.1:"+((ServletWebServerApplicationContext)c).getWebServer().getPort()+path;
    }
    private static Map<String,Object> measure(ConfigurableApplicationContext c,LocalDate day,int n,
            AtomicInteger accepted,Set<String> hashes) throws Exception {
        String uri=url(c,"/telemetry/daily")+"?date="+day+"&scope_path="+SCOPE;
        int before=accepted.get(),errors=0,mv=0;long startPhase=System.nanoTime();var times=new ArrayList<Double>();
        Set<Long> revisions=new TreeSet<>();Set<String> sourceVectors=new TreeSet<>();Instant oldest=null;String lastHash=null;double maxAgeMs=0;
        for(int i=0;i<n;i++) {
            long start=System.nanoTime();var response=HTTP.send(HttpRequest.newBuilder(URI.create(uri)).timeout(Duration.ofSeconds(10))
                    .header("Authorization","Bearer benchmark").GET().build(),HttpResponse.BodyHandlers.ofString());
            times.add((System.nanoTime()-start)/1e6);
            if(response.statusCode()!=200){errors++;continue;}
            var body=JSON.readTree(response.body());var meta=body.path("meta");
            lastHash=HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(JSON.writeValueAsBytes(body.get("data"))));
            if(hashes!=null)hashes.add(lastHash);
            sourceVectors.add(JSON.writeValueAsString(meta.path("source_revisions")));
            revisions.add(meta.path("revision").asLong());if(meta.path("projection").asText().equals("mv_telemetry_vehicle"))mv++;
            var watermark=meta.path("data_as_of");if(!watermark.isNull()) {var at=Instant.parse(watermark.asText());if(oldest==null||at.isBefore(oldest))oldest=at;maxAgeMs=Math.max(maxAgeMs,Duration.between(at,Instant.now()).toMillis());}
        }
        if(errors>0)throw new IllegalStateException("benchmark API errors="+errors+" uri="+uri);
        var result=new LinkedHashMap<String,Object>();result.put("requests",n);result.put("errors",errors);result.put("latency_ms",percentiles(times));
        result.put("throughput_rps",n/((System.nanoTime()-startPhase)/1e9));result.put("ingest_accepted_during",accepted.get()-before);
        result.put("mv_reads",mv);result.put("raw_reads",n-mv);result.put("revisions",revisions);result.put("source_vectors",sourceVectors);result.put("max_build_age_ms",maxAgeMs);result.put("oldest_data_as_of",oldest==null?null:oldest.toString());
        result.put("last_data_sha256",lastHash);return result;
    }
    private static Map<String,Double> percentiles(List<Double> input) {
        var times=new ArrayList<>(input);Collections.sort(times);var out=new LinkedHashMap<String,Double>();
        for(var p:Map.of("p50",0.5,"p95",0.95,"p99",0.99).entrySet())out.put(p.getKey(),times.isEmpty()?0:times.get((int)Math.ceil(p.getValue()*times.size())-1));
        return out;
    }
}

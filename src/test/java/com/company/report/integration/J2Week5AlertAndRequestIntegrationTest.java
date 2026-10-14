package com.company.report.integration;

import com.company.report.alerting.adapter.out.*;
import com.company.report.alerting.application.port.J2AlertMetricsReader.Sample;
import com.company.report.alerting.application.usecase.J2AlertEvaluationService;
import com.company.report.alerting.domain.*;
import com.company.report.access.adapter.out.PostgresScopeGrantReader;
import com.company.report.access.application.usecase.ReportAccessService;
import com.company.report.requestreport.adapter.out.*;
import com.company.report.requestreport.application.usecase.RequestReportService;
import com.company.report.shared.ScopePath;
import com.company.report.shared.adapter.out.*;
import com.company.report.shared.application.port.ReportCache;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.*;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import static org.junit.jupiter.api.Assertions.*;

@Testcontainers
class J2Week5AlertAndRequestIntegrationTest {
    @Container static final PostgreSQLContainer<?> DB=new PostgreSQLContainer<>("postgres:15-alpine")
        .withUsername("b2b_portal").withPassword("test")
        .withNetworkMode(System.getenv().getOrDefault("W4_TEST_NETWORK","bridge"));
    static JdbcTemplate jdbc;
    static final Instant FROM=Instant.parse("2026-10-10T17:00:00Z"),TO=FROM.plusSeconds(7200);
    @BeforeAll static void setup() {
        jdbc=MockFleetEvents.migrate(DB);
        jdbc.update("UPDATE authz.user_role_assignment SET scope_node='vn.xanh_ha_noi',scope_mode='SELF_AND_CHILDREN',active=true,revoked_at=NULL WHERE user_account_id=7005");
    }
    @BeforeEach void reset() { jdbc.execute("TRUNCATE ops.request_log,ops.alert,ops.alert_state,ops.alert_observation"); }
    void insert(String table,int n,int errors) {
        String idColumn=table.equals("ops.request_log")?"":"id,";
        String idValue=table.equals("ops.request_log")?"":"nextval(pg_get_serial_sequence('ops.request_log','id')),";
        jdbc.update("INSERT INTO "+table+"("+idColumn+"occurred_at,country_code,tenant_path,request_id,http_method,route_template,http_status,duration_ms,outcome,component) "
                +"SELECT "+idValue+"?::timestamptz,'vn','vn.xanh_ha_noi',gen_random_uuid(),'GET','/j2',CASE WHEN g<=? THEN 500 ELSE 200 END,900,"
                +"CASE WHEN g<=? THEN 'SERVER_ERROR' ELSE 'SUCCESS' END,'j2' FROM generate_series(1,?) g",FROM.toString(),errors,errors,n);
    }
    long version() { return jdbc.queryForObject("SELECT revision FROM ops.dataset_revision WHERE dataset='request_log' AND target_date='2026-10-11'",Long.class); }
    @Test void statementVersionIsAtomicCoversDirectPartitionCorrectionAndDeletion() {
        insert("ops.request_log",200,20); long v=version();
        insert("ops.request_log",100,0); assertEquals(v+1,version());
        var child=jdbc.queryForObject("SELECT tableoid::regclass::text FROM ops.request_log LIMIT 1",String.class);
        insert(child,5,0);assertEquals(v+2,version());
        var tx=new TransactionTemplate(new DataSourceTransactionManager(jdbc.getDataSource()));
        tx.execute(s->{insert("ops.request_log",50,50);s.setRollbackOnly();return null;});
        assertEquals(v+2,version()); assertEquals(305,jdbc.queryForObject("SELECT count(*) FROM ops.request_log",Integer.class));
        jdbc.update("UPDATE ops.request_log SET duration_ms=100 WHERE component='j2'"); assertEquals(v+3,version());
        jdbc.update("DELETE FROM ops.request_log WHERE component='j2'");assertEquals(v+4,version());
        jdbc.update("DELETE FROM ops.request_log WHERE component='j2'");assertEquals(v+4,version());
    }
    @Test void twoCachedRequestEndpointsInvalidateAfterCommitAndRespectFreshGrants() {
        insert("ops.request_log",200,20);
        class Cache implements ReportCache {
            Map<String,String> rows=new HashMap<>();int puts=0;
            public Optional<String> get(String j,String k){return Optional.ofNullable(rows.get(k));}
            public void put(String j,String k,String v){rows.put(k,v);puts++;}
            public void evictJob(String j){rows.clear();}
        }
        var cache=new Cache();var access=new ReportAccessService(new PostgresScopeGrantReader(jdbc),Clock.systemUTC());
        var reader=new PostgresRequestReportReader(jdbc,access,new RequestReportService(new PostgresRequestReportQueryAdapter(jdbc,5)),
                new PostgresDatasetVersionReader(jdbc),cache,new ObjectMapper().findAndRegisterModules());
        var scope=ScopePath.parse("vn.xanh_ha_noi");
        var first=reader.hourly(7005,scope,FROM,TO,null,null);
        assertEquals(first.rows(),reader.hourly(7005,scope,FROM,TO,null,null).rows());
        reader.topErrors(7005,scope,FROM,TO,null,null,20);reader.topErrors(7005,scope,FROM,TO,null,null,20);
        assertEquals(2,cache.puts);assertNotNull(first.version().committedAt());
        insert("ops.request_log",100,0);var second=reader.hourly(7005,scope,FROM,TO,null,null);
        assertTrue(second.version().revision()>first.version().revision());assertEquals(300,second.rows().get(0).totalRequests());
        var tx=new TransactionTemplate(new DataSourceTransactionManager(jdbc.getDataSource()));
        tx.execute(s->{insert("ops.request_log",100,0);s.setRollbackOnly();return null;});
        assertEquals(second.version().revision(),reader.hourly(7005,scope,FROM,TO,null,null).version().revision());
        jdbc.update("UPDATE authz.user_role_assignment SET active=false,revoked_at=clock_timestamp() WHERE user_account_id=7005");
        try { assertThrows(com.company.report.access.domain.ScopeAccessDeniedException.class,()->reader.hourly(7005,scope,FROM,TO,null,null)); }
        finally { jdbc.update("UPDATE authz.user_role_assignment SET active=true,revoked_at=NULL WHERE user_account_id=7005"); }
    }
    @Test void productionReaderUsesRawRequestPercentileAndCaseTick() {
        insert("ops.request_log",200,20);
        jdbc.update("INSERT INTO ops.error_case(id,fingerprint,source,component,error_category,error_code,title,severity,due_at) "
                +"VALUES ('j2-overdue','j2-overdue','test','j2','INFRA','TEST','test','P1',?::timestamptz)",FROM.toString());
        try {
            var metrics=new PostgresJ2AlertMetricsReader(jdbc);
            var samples=new ArrayList<>(metrics.read(LocalDate.parse("2026-10-11"),LocalDate.parse("2026-10-11"),TO));
            samples.addAll(metrics.readCases(TO));
            assertTrue(samples.stream().anyMatch(s->s.rule()==J2AlertRule.R1_REQUEST_ERROR_RATE && s.signal()==Signal.BREACH));
            assertTrue(samples.stream().anyMatch(s->s.rule()==J2AlertRule.R2_REQUEST_P95 && s.signal()==Signal.BREACH));
            assertTrue(samples.stream().anyMatch(s->s.scopeKey().equals("case:j2-overdue") && s.signal()==Signal.BREACH));
            new J2AlertEvaluationService(new PostgresAlertStore(jdbc),metrics).evaluate(LocalDate.parse("2026-10-11"),LocalDate.parse("2026-10-11"),TO);
            jdbc.update("DELETE FROM ops.request_log");
            assertTrue(metrics.read(LocalDate.parse("2026-10-11"),LocalDate.parse("2026-10-11"),TO).stream()
                    .anyMatch(s->s.rule()==J2AlertRule.R1_REQUEST_ERROR_RATE && s.signal()==Signal.ABSENT));
            var service=new J2AlertEvaluationService(new PostgresAlertStore(jdbc),(f,t,n)->samples);
            service.evaluate(LocalDate.parse("2026-10-11"),LocalDate.parse("2026-10-11"),TO);
            assertTrue(service.evaluate(LocalDate.parse("2026-10-11"),LocalDate.parse("2026-10-11"),TO).stream()
                    .allMatch(d->d.action()==Decision.Action.ALREADY_SEEN));
        } finally {jdbc.update("DELETE FROM ops.error_case WHERE id='j2-overdue'");}
    }
    @Test void productionTelemetryRuleFiresAndCorrectedDayResolves() {
        LocalDate from=LocalDate.parse("2026-10-09"),to=from.plusDays(1);
        var tx=new TransactionTemplate(new DataSourceTransactionManager(jdbc.getDataSource()));
        try {
            tx.executeWithoutResult(status->{
                jdbc.update("""
                    INSERT INTO rpt.vehicle_daily_snapshot(snapshot_date,vehicle_id,country_code,owning_tenant_path,owning_tenant_id,
                        vin,status,has_active_driver,unassigned_days,is_new,status_changed)
                    SELECT day::date,9100000000+g,'vn','vn.xanh_ha_noi',2,'T1-'||g,'OPERATIONAL',false,0,false,false
                    FROM generate_series(?::date,?::date,'1 day') day CROSS JOIN generate_series(1,100) g
                    """,from,to);
                var writer=new PostgresDatasetRevisionWriter(jdbc);
                for(LocalDate day=from;!day.isAfter(to);day=day.plusDays(1)) {
                    writer.bump("fleet_vehicle_snapshot",day);writer.bump("telemetry_daily_snapshot",day);
                }
            });
            var service=new J2AlertEvaluationService(new PostgresAlertStore(jdbc),new PostgresJ2AlertMetricsReader(jdbc));
            service.evaluate(from,to,TO);
            assertEquals(2,jdbc.queryForObject("SELECT count(*) FROM ops.alert WHERE rule_id='T1_TELEMETRY_MISSING' AND status='OPEN'",Integer.class));
            tx.executeWithoutResult(status->{
                jdbc.update("""
                    INSERT INTO rpt.telemetry_daily_snapshot(snapshot_date,vehicle_id,revision,owning_tenant_path,data_status,soh_pct_last)
                    SELECT ?,9100000000+g,1,'vn.xanh_ha_noi','COMPLETE',90 FROM generate_series(1,100) g
                    """,to);
                new PostgresDatasetRevisionWriter(jdbc).bump("telemetry_daily_snapshot",to);
            });
            service.evaluate(from,to,TO);
            assertEquals(0,jdbc.queryForObject("SELECT count(*) FROM ops.alert WHERE rule_id='T1_TELEMETRY_MISSING' AND status='OPEN'",Integer.class));
        } finally {
            jdbc.update("DELETE FROM rpt.telemetry_daily_snapshot WHERE vehicle_id BETWEEN 9100000001 AND 9100000100");
            jdbc.update("DELETE FROM rpt.vehicle_daily_snapshot WHERE vin LIKE 'T1-%'");
        }
    }
    @Test void labelledReplayMeasuresAllRulesUsingProductionStoreAndEvaluator() throws Exception {
        var perRule=new LinkedHashMap<String,Object>();int tp=0,fp=0,fn=0;double delay=0;
        var lines=new String(getClass().getResourceAsStream("/alerts/j2-incidents.csv").readAllBytes(),java.nio.charset.StandardCharsets.UTF_8).lines().skip(1).toList();
        for(String line:lines) {
            String[] a=line.split(",");var rule=J2AlertRule.valueOf(a[1]);boolean truth=Boolean.parseBoolean(a[2]);
            long n=Long.parseLong(a[3]),errors=Long.parseLong(a[4]),vehicles=Long.parseLong(a[6]),missing=Long.parseLong(a[7]);
            Signal signal=switch(rule) {
                case R1_REQUEST_ERROR_RATE->J2AlertConditions.errorRate(n,errors);
                case R2_REQUEST_P95->J2AlertConditions.latency(n,Double.parseDouble(a[5]));
                case C1_P1_CASE_OVERDUE->J2AlertConditions.overdue(Boolean.parseBoolean(a[9]),Boolean.parseBoolean(a[10]));
                case T1_TELEMETRY_MISSING->J2AlertConditions.missing(vehicles,missing,Boolean.parseBoolean(a[8]));
            };
            Duration step=rule==J2AlertRule.T1_TELEMETRY_MISSING?Duration.ofDays(1):Duration.ofHours(1);
            var samples=new ArrayList<Sample>();
            for(int i=0;i<rule.policy().consecutive();i++)samples.add(new Sample(rule,"fixture:"+a[0],FROM.plus(step.multipliedBy(i+1)),signal,a[0]));
            var svc=new J2AlertEvaluationService(new PostgresAlertStore(jdbc),(f,t,now)->samples);
            var decisions=svc.evaluate(LocalDate.parse("2026-10-11"),LocalDate.parse("2026-10-12"),FROM.plus(Duration.ofDays(3)));
            boolean detected=decisions.stream().anyMatch(d->d.action()==Decision.Action.FIRE);
            if(truth&&detected){tp++;delay+=step.toSeconds()*rule.policy().consecutive();}else if(!truth&&detected)fp++;else if(truth)fn++;
            @SuppressWarnings("unchecked") var counters=(Map<String,Integer>)perRule.computeIfAbsent(rule.name(),r->new LinkedHashMap<>(Map.of("tp",0,"fp",0,"fn",0)));
            if(truth && detected)counters.merge("mttd_seconds_sum",(int)(step.toSeconds()*rule.policy().consecutive()),Integer::sum);
            String field=truth?(detected?"tp":"fn"):(detected?"fp":null);if(field!=null)counters.put(field,counters.get(field)+1);
            if(!a[0].equals("normal_02_batch")) assertEquals(truth,detected,a[0]);
            assertTrue(new J2AlertEvaluationService(new PostgresAlertStore(jdbc),(f,t,now)->samples)
                    .evaluate(LocalDate.parse("2026-10-11"),LocalDate.parse("2026-10-12"),FROM.plus(Duration.ofDays(3))).stream().allMatch(d->d.action()==Decision.Action.ALREADY_SEEN || d.action()==Decision.Action.NONE));
        }
        for(var entry:perRule.entrySet()) {
            @SuppressWarnings("unchecked") var counts=(Map<String,Integer>)entry.getValue();
            var quality=new LinkedHashMap<String,Object>();quality.putAll(counts);
            quality.put("precision",counts.get("tp").doubleValue()/(counts.get("tp")+counts.get("fp")));
            quality.put("recall",counts.get("tp").doubleValue()/(counts.get("tp")+counts.get("fn")));
            quality.put("mttd_seconds",counts.getOrDefault("mttd_seconds_sum",0).doubleValue()/counts.get("tp"));
            entry.setValue(quality);
        }
        double recall=(double)tp/(tp+fn);assertTrue(recall>=0.60);
        Path out=Path.of("build/j2-alert-quality.json");Files.createDirectories(out.getParent());
        new ObjectMapper().writerWithDefaultPrettyPrinter().writeValue(out.toFile(),Map.of("tp",tp,"fp",fp,"fn",fn,
                "precision",(double)tp/(tp+fp),"recall",recall,"mttd_seconds",delay/tp,"rules",perRule,"fixture","j2-incidents.csv"));
    }
    @Test void caseTickStillRunsWhenTrafficMetricsFail() {
        var rule=J2AlertRule.C1_P1_CASE_OVERDUE;
        var reader=new com.company.report.alerting.application.port.J2AlertMetricsReader() {
            public List<Sample> read(LocalDate from,LocalDate to,Instant now) {throw new IllegalStateException("metric outage");}
            public List<Sample> readCases(Instant now) {return List.of(new Sample(rule,"case:independent",now,Signal.BREACH,"overdue"));}
        };
        var service=new J2AlertEvaluationService(new PostgresAlertStore(jdbc),reader);
        assertThrows(IllegalStateException.class,()->service.evaluate(LocalDate.parse("2026-10-11"),LocalDate.parse("2026-10-11"),TO));
        assertEquals(1,jdbc.queryForObject("SELECT count(*) FROM ops.alert WHERE scope_key='case:independent' AND status='OPEN'",Integer.class));
    }
    @Test void fourRulesPersistDeduplicateRecoverAndReplayCorrection() throws Exception {
        var pool=Executors.newFixedThreadPool(2);
        try {
            for(var rule:J2AlertRule.values()) {
                String scope="durable:"+rule;var at=FROM;
                var store=new PostgresAlertStore(jdbc);
                for(int i=1;i<rule.policy().consecutive();i++)store.apply(rule.name(),scope,rule.runbook(),rule.policy(),new Observation(at.minusSeconds(i*3600L),Signal.BREACH,"test"));
                var futures=List.of(pool.submit(()->new PostgresAlertStore(jdbc).apply(rule.name(),scope,rule.runbook(),rule.policy(),new Observation(at,Signal.BREACH,"test"))),
                        pool.submit(()->new PostgresAlertStore(jdbc).apply(rule.name(),scope,rule.runbook(),rule.policy(),new Observation(at,Signal.BREACH,"test"))));
                assertEquals(1,futures.stream().map(f->{try{return f.get().action();}catch(Exception e){throw new RuntimeException(e);}}).filter(a->a==Decision.Action.FIRE).count());
                for(int i=1;i<=rule.policy().recovery();i++)store.apply(rule.name(),scope,rule.runbook(),rule.policy(),new Observation(at.plusSeconds(i*3600L),Signal.OK,"recovered"));
                assertEquals(0,jdbc.queryForObject("SELECT count(*) FROM ops.alert WHERE scope_key=? AND status='OPEN'",Integer.class,scope));
                // Correction to the last recovery observation replaces its slot in V25 history.
                store.apply(rule.name(),scope,rule.runbook(),rule.policy(),new Observation(at.plusSeconds(rule.policy().recovery()*3600L),Signal.BREACH,"correction"));
                assertEquals(1,jdbc.queryForObject("SELECT count(*) FROM ops.alert WHERE scope_key=?",Integer.class,scope));
            }
        } finally {pool.shutdownNow();}
    }
}

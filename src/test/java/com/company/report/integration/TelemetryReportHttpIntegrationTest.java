package com.company.report.integration;

import com.company.report.App;
import com.company.report.access.adapter.in.*;
import com.company.report.access.adapter.out.PostgresScopeGrantReader;
import com.company.report.access.application.usecase.ReportAccessService;
import com.company.report.bootstrap.TelemetryReportConfiguration;
import com.company.report.shared.ScopePath;
import com.company.report.shared.KeysetCursor;
import com.company.report.shared.adapter.in.GlobalExceptionHandler;
import com.company.report.shared.adapter.out.PostgresDatasetVersionReader;
import com.company.report.shared.application.JobNames;
import com.company.report.shared.application.OperationsUnavailableException;
import com.company.report.shared.application.port.DatasetVersionReader;
import com.company.report.telemetry.adapter.in.TelemetryReportController;
import com.company.report.telemetry.adapter.out.*;
import com.company.report.telemetry.application.usecase.TelemetryDayService;
import com.company.report.telemetry.domain.TelemetryStatus;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.util.UriComponentsBuilder;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.*;
import java.time.*;
import java.net.ServerSocket;
import java.util.*;
import java.util.concurrent.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(classes=App.class,webEnvironment=SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties="reports.api-tokens=self:7002,tree:7005,global:7036,none:999999")
@Testcontainers
class TelemetryReportHttpIntegrationTest {
    @Container @ServiceConnection static final PostgreSQLContainer<?> DB = new PostgreSQLContainer<>("postgres:15-alpine")
            .withUsername("b2b_portal").withPassword("test").withCommand("postgres","-c","timezone=Pacific/Chatham")
            .withNetworkMode(System.getenv().getOrDefault("W4_TEST_NETWORK","bridge"));
    private static final String NODE="vn.xanh_ha_noi", TEL="telemetry_daily_snapshot";
    private static final LocalDate DAY=LocalDate.of(2026,9,22);
    private static final List<String> PATHS=List.of("/telemetry/daily","/telemetry/vehicles");
    @Autowired private TestRestTemplate http;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private ObjectMapper json;

    @BeforeEach void fixture() {
        jdbc.execute("TRUNCATE rpt.telemetry_daily_snapshot, rpt.vehicle_daily_snapshot, ops.job_run_log CASCADE");
        jdbc.update("DELETE FROM ops.dataset_revision WHERE dataset IN (?,?)",JobNames.FLEET_VEHICLE_SNAPSHOT,TEL);
        jdbc.update("DELETE FROM identity.tenant WHERE id IN (8100,8101,8102)");
        jdbc.update("UPDATE authz.user_role_assignment SET active=true, revoked_at=NULL WHERE user_account_id=7005");
        new ResourceDatabasePopulator(new ClassPathResource("telemetry/scoped-daily.sql")).execute(jdbc.getDataSource());
        for (String job : List.of(JobNames.FLEET_VEHICLE_SNAPSHOT,TEL)) version(job,DAY,"SUCCESS");
    }
    private void version(String job, LocalDate day, String state) {
        jdbc.update("INSERT INTO ops.job_run_log(job_name,target_date,status,finished_at) VALUES (?,?,?,CASE WHEN ?='RUNNING' THEN NULL ELSE clock_timestamp() END)",job,day,state,state);
    }
    private ResponseEntity<String> read(String path, String token, Map<String,String> overrides) {
        var params=new LinkedHashMap<>(Map.of("scope_path",NODE,"date",DAY.toString()));
        overrides.forEach((k,v)->{ if(v==null) params.remove(k); else params.put(k,v); });
        var uri=UriComponentsBuilder.fromPath(path); params.forEach(uri::queryParam);
        var headers=new HttpHeaders(); if(token!=null) headers.setBearerAuth(token);
        return http.exchange(uri.build().encode().toUri(),HttpMethod.GET,new HttpEntity<>(headers),String.class);
    }
    private JsonNode ok(String path,String token,Map<String,String> params) throws Exception {
        var response=read(path,token,params); assertEquals(HttpStatus.OK,response.getStatusCode(),response.getBody());
        assertEquals("no-store",response.getHeaders().getCacheControl());
        var result=json.readTree(response.getBody()); var meta=result.path("meta");
        assertTrue(meta.get("data_as_of").isNull()); assertEquals(0,meta.get("revision").asLong());
        assertEquals(2,meta.path("source_revisions").size());
        assertNotNull(Instant.parse(meta.get("read_transaction_started_at").asText()));
        assertNotNull(Instant.parse(meta.get("generated_at").asText()));
        assertEquals(2,meta.path("source_versions").size());
        return result;
    }

    @Test void authenticationScopeAndRevocationApplyToBothRoutes() throws Exception {
        for(String path:PATHS) {
            for(String token:Arrays.asList(null,"bad")) assertEquals(HttpStatus.UNAUTHORIZED,read(path,token,Map.of()).getStatusCode());
            assertEquals(HttpStatus.FORBIDDEN,read(path,"none",Map.of()).getStatusCode());
            for(String scope:List.of(NODE+".cau_giay",NODE+"_other","us.company"))
                assertEquals(HttpStatus.FORBIDDEN,read(path,"self",Map.of("scope_path",scope,"caller","7036")).getStatusCode());
            ok(path,"global",Map.of("scope_path","us.company"));
            assertEquals(HttpStatus.FORBIDDEN,read(path,"tree",Map.of("scope_path","us.company")).getStatusCode());
        }
        jdbc.update("UPDATE authz.user_role_assignment SET active=false,revoked_at=clock_timestamp() WHERE user_account_id=7005");
        for(String path:PATHS) assertEquals(HttpStatus.FORBIDDEN,read(path,"tree",Map.of()).getStatusCode());
    }

    @Test void dailyPreservesUnitsScopeAndNullRatherThanReturningAncestorRollup() throws Exception {
        var own=ok(PATHS.get(0),"self",Map.of()).path("data");
        assertEquals(DAY.toString(),own.get("date").asText()); assertEquals(NODE,own.get("scope_path").asText());
        assertEquals(6,own.get("vehicles_total").asLong()); assertEquals(4,own.get("vehicles_reporting").asLong());
        assertEquals(3,own.get("vehicles_missing").asLong()); assertEquals(2,own.get("vehicles_silent").asLong());
        assertEquals(0.6667,own.get("reporting_rate").asDouble(),1e-9); assertEquals(80,own.get("avg_soh_pct").asDouble());
        assertEquals(1,own.get("vehicles_soh_below_80").asLong()); assertEquals(1,own.get("vehicles_temp_alert").asLong());
        var tree=ok(PATHS.get(0),"tree",Map.of()).path("data"); assertEquals(8,tree.get("vehicles_total").asLong());
        assertEquals(tree,ok(PATHS.get(0),"global",Map.of()).path("data"));
        var empty=ok(PATHS.get(0),"global",Map.of("scope_path","vn.empty")).path("data");
        assertEquals(0,empty.get("vehicles_total").asLong()); assertTrue(empty.get("reporting_rate").isNull()); assertTrue(empty.get("avg_soh_pct").isNull());
    }

    @Test void missingAndBigintCursorKeepLatestRevisionAndHiddenFieldsPrivate() throws Exception {
        var rows=ok(PATHS.get(1),"self",Map.of("data_status","MISSING")).path("data");
        assertEquals(List.of(4000000002L,4000000004L,4000000006L),ids(rows));
        for(int index:List.of(0,2)) for(String field:List.of("telemetry_revision","soh_pct_last","job_run_id")) assertTrue(rows.get(index).get(field).isNull());
        var all=ok(PATHS.get(1),"self",Map.of()).path("data"); assertEquals(2,all.get(0).get("telemetry_revision").asInt());
        assertEquals(70,all.get(0).get("soh_pct_last").asDouble()); assertTrue(all.get(0).get("odo_end_km").isNull());
        assertEquals("PARTIAL",all.get(2).get("data_status").asText()); assertTrue(all.get(2).get("soh_pct_last").isNull());
        var found=new ArrayList<Long>(); String cursor=null;
        do {
            var params=new HashMap<>(Map.of("data_status","MISSING","page_size","1")); if(cursor!=null) params.put("cursor",cursor);
            var response=ok(PATHS.get(1),"tree",params); found.addAll(ids(response.path("data")));
            cursor=response.path("meta").get("next_cursor").isNull()?null:response.path("meta").get("next_cursor").asText();
            assertTrue(found.size()<=4);
        } while(cursor!=null);
        assertEquals(List.of(4000000002L,4000000004L,4000000006L,4000000008L),found);
    }
    private static List<Long> ids(JsonNode rows) {
        var ids=new ArrayList<Long>(); rows.forEach(r->ids.add(r.get("vehicle_id").asLong())); return ids;
    }
    private String firstCursor() throws Exception {
        return ok(PATHS.get(1),"tree",Map.of("data_status","MISSING","page_size","1")).path("meta").get("next_cursor").asText();
    }

    @Test void cursorBindsScopePolicyDateStatusAndBothSourceVersions() throws Exception {
        String cursor=firstCursor();
        String fingerprint=new String(Base64.getUrlDecoder().decode(cursor),java.nio.charset.StandardCharsets.UTF_8).split("\\|",-1)[3];
        for(String bad:List.of(new KeysetCursor("VEHICLE_ID",0,0,fingerprint).encode(),new KeysetCursor("VEHICLE_ID",1,4000000002L,fingerprint).encode(),new KeysetCursor("OTHER",0,4000000002L,fingerprint).encode()))
            assertEquals(HttpStatus.UNPROCESSABLE_ENTITY,read(PATHS.get(1),"tree",Map.of("data_status","MISSING","cursor",bad)).getStatusCode());
        for(var changes:List.of(Map.of("scope_path",NODE+".cau_giay"),Map.of("date","2026-09-21"),Map.of("data_status","COMPLETE"))) {
            var p=new HashMap<>(Map.of("data_status","MISSING","cursor",cursor)); p.putAll(changes);
            assertEquals(HttpStatus.UNPROCESSABLE_ENTITY,read(PATHS.get(1),"tree",p).getStatusCode());
        }
        assertEquals(HttpStatus.UNPROCESSABLE_ENTITY,read(PATHS.get(1),"self",Map.of("data_status","MISSING","cursor",cursor)).getStatusCode());
        version(TEL,DAY.plusDays(1),"SUCCESS"); version("telemetry_daily_rollup",DAY,"SUCCESS");
        ok(PATHS.get(1),"tree",Map.of("data_status","MISSING","cursor",cursor));
        version(TEL,DAY,"SUCCESS");
        assertEquals(HttpStatus.UNPROCESSABLE_ENTITY,read(PATHS.get(1),"tree",Map.of("data_status","MISSING","cursor",cursor)).getStatusCode());
        cursor=firstCursor(); version(JobNames.FLEET_VEHICLE_SNAPSHOT,DAY,"SUCCESS");
        assertEquals(HttpStatus.UNPROCESSABLE_ENTITY,read(PATHS.get(1),"tree",Map.of("data_status","MISSING","cursor",cursor)).getStatusCode());
    }

    @Test void correctionAndRebuildingNeverContinueOldPagination() throws Exception {
        String cursor=firstCursor(); version(TEL,DAY,"RUNNING");
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE,read(PATHS.get(1),"tree",Map.of("data_status","MISSING","cursor",cursor)).getStatusCode());
        assertTrue(ok(PATHS.get(0),"tree",Map.of()).path("meta").get("rebuilding").asBoolean());
        jdbc.update("INSERT INTO rpt.telemetry_daily_snapshot(snapshot_date,vehicle_id,revision,owning_tenant_path,data_status,soh_pct_last) VALUES (?,4000000002,1,?::ltree,'COMPLETE',95)",DAY,NODE);
        jdbc.update("UPDATE ops.job_run_log SET status='SUCCESS',finished_at=clock_timestamp() WHERE status='RUNNING'");
        assertEquals(HttpStatus.UNPROCESSABLE_ENTITY,read(PATHS.get(1),"tree",Map.of("data_status","MISSING","cursor",cursor)).getStatusCode());
        assertEquals(List.of(4000000004L,4000000006L,4000000008L),ids(ok(PATHS.get(1),"tree",Map.of("data_status","MISSING")).path("data")));
    }

    @Test void missingInvalidParametersAndMalformedCursorReturn422() {
        for(String path:PATHS) {
            for(String field:List.of("date","scope_path")) assertEquals(HttpStatus.UNPROCESSABLE_ENTITY,read(path,"global",Collections.singletonMap(field,null)).getStatusCode());
            for(var params:List.of(Map.of("date","2026-02-30"),Map.of("date","bad"),Map.of("scope_path","VN"),Map.of("scope_path","vn.")))
                assertEquals(HttpStatus.UNPROCESSABLE_ENTITY,read(path,"tree",params).getStatusCode());
        }
        for(var params:List.of(Map.of("page_size","0"),Map.of("page_size","201"),Map.of("page_size","no"),
                Map.of("sort","id;drop"),Map.of("data_status","invalid"),Map.of("data_status",""),Map.of("cursor",""),Map.of("cursor","bad"),Map.of("cursor","x".repeat(513))))
            assertEquals(HttpStatus.UNPROCESSABLE_ENTITY,read(PATHS.get(1),"tree",params).getStatusCode());
    }

    @Test void emptyDayAndPageSize200UseLookaheadWithoutTruncatingMissingVehicles() throws Exception {
        String date=DAY.plusDays(2).toString();
        assertEquals(0,ok(PATHS.get(1),"self",Map.of("date",date)).path("data").size());
        jdbc.update("""
                INSERT INTO rpt.vehicle_daily_snapshot(snapshot_date,vehicle_id,country_code,owning_tenant_path,owning_tenant_id,
                    vin,status,has_active_driver,unassigned_days,is_new,status_changed)
                SELECT ?::date,9000000000+g,'vn',?::ltree,2,'http-limit-'||g,'OPERATIONAL',false,0,false,false
                FROM generate_series(1,201) g
                """,date,NODE);
        var first=ok(PATHS.get(1),"self",Map.of("date",date,"data_status","MISSING","page_size","200","sort","VEHICLE_ID"));
        assertEquals(200,first.path("data").size());
        var last=ok(PATHS.get(1),"self",Map.of("date",date,"data_status","MISSING","page_size","200","cursor",first.path("meta").get("next_cursor").asText()));
        assertEquals(List.of(9000000201L),ids(last.path("data"))); assertTrue(last.path("meta").get("next_cursor").isNull());
    }

    @Test void versionsDataAndGrantsShareReadOnlyRepeatableSnapshotDuringConcurrentCorrection() throws Exception {
        var access=new ReportAccessService(new PostgresScopeGrantReader(jdbc),Clock.systemUTC());
        var delegate=new PostgresDatasetVersionReader(jdbc);
        var pinned=new CountDownLatch(1); var changed=new CountDownLatch(1);
        DatasetVersionReader paused=(job,from,to)->{
            assertEquals("on",jdbc.queryForObject("SHOW transaction_read_only",String.class));
            assertEquals("repeatable read",jdbc.queryForObject("SHOW transaction_isolation",String.class));
            var value=delegate.current(job,from,to);
            if(job.equals(JobNames.FLEET_VEHICLE_SNAPSHOT)) {
                pinned.countDown(); try { if(!changed.await(10,TimeUnit.SECONDS)) throw new AssertionError("writer did not finish"); }
                catch(InterruptedException ex) { Thread.currentThread().interrupt(); throw new AssertionError(ex); }
            }
            return value;
        };
        var reader=new PostgresTelemetryReportReader(jdbc,access,paused,new TelemetryDayService(new PostgresTelemetryDayQueryAdapter(jdbc,5)));
        var before=delegate.current(TEL,DAY,DAY); var workers=Executors.newSingleThreadExecutor();
        try {
            var result=workers.submit(()->reader.daily(7005,ScopePath.parse(NODE),DAY)); assertTrue(pinned.await(10,TimeUnit.SECONDS));
            var transaction=new org.springframework.transaction.support.TransactionTemplate(new org.springframework.jdbc.datasource.DataSourceTransactionManager(jdbc.getDataSource()));
            transaction.executeWithoutResult(status->{jdbc.update("UPDATE rpt.telemetry_daily_snapshot SET soh_pct_last=1 WHERE vehicle_id=4000000001 AND revision=2");
            version(TEL,DAY,"SUCCESS");
            jdbc.update("UPDATE authz.user_role_assignment SET active=false,revoked_at=clock_timestamp() WHERE user_account_id=7005");
            new com.company.report.shared.adapter.out.PostgresDatasetRevisionWriter(jdbc).bump(TEL,DAY);});
            changed.countDown(); var read=result.get(10,TimeUnit.SECONDS);
            assertEquals(before,read.telemetryVersion()); assertEquals(80,read.data().avgSohPct());
            assertEquals(0,read.revision());assertNull(read.dataAsOf());assertNotNull(delegate.current(TEL,DAY,DAY).committedAt());
            assertNotEquals(before,delegate.current(TEL,DAY,DAY));
            assertEquals(HttpStatus.FORBIDDEN,read(PATHS.get(0),"tree",Map.of()).getStatusCode());
        } finally { changed.countDown(); workers.shutdownNow(); }
    }

    @Test void locksAndRefusedConnectionsReturnSanitized503AndNoDatasourceDoesNotFakeEmpty() throws Exception {
        try(var lock=jdbc.getDataSource().getConnection()) {
            lock.setAutoCommit(false);
            try(var statement=lock.createStatement()) {
                statement.execute("LOCK rpt.telemetry_daily_snapshot IN ACCESS EXCLUSIVE MODE");
                for(String path:PATHS) {
                    var response=read(path,"self",Map.of()); assertEquals(HttpStatus.SERVICE_UNAVAILABLE,response.getStatusCode());
                    assertFalse(response.getBody().contains("SELECT"));
                }
            } finally { lock.rollback(); }
        }
        int port; try(var socket=new ServerSocket(0)) { port=socket.getLocalPort(); }
        var dead=new JdbcTemplate(new DriverManagerDataSource("jdbc:postgresql://127.0.0.1:"+port+"/missing?connectTimeout=1","outage-user","outage-secret"));
        var config=new TelemetryReportConfiguration();
        var access=new ReportAccessService(new PostgresScopeGrantReader(jdbc),Clock.systemUTC());
        var versions=new PostgresDatasetVersionReader(jdbc);
        var mvc=MockMvcBuilders.standaloneSetup(new TelemetryReportController(config.telemetryReportReader(Optional.of(dead),access,versions,new com.company.report.shared.adapter.out.NoReportCache(),json,false)))
                .setControllerAdvice(new AccessExceptionHandler(),new GlobalExceptionHandler()).addFilters(new ReportCallerFilter("self:7002",json)).build();
        for(String path:PATHS) {
            var result=mvc.perform(get(path).header("Authorization","Bearer self").param("scope_path",NODE).param("date",DAY.toString()))
                    .andExpect(status().isServiceUnavailable()).andReturn();
            for(String secret:List.of("outage-user","outage-secret","jdbc:","SELECT")) assertFalse(result.getResponse().getContentAsString().contains(secret));
        }
        var empty=config.telemetryReportReader(Optional.empty(),access,versions,new com.company.report.shared.adapter.out.NoReportCache(),json,false);
        assertThrows(OperationsUnavailableException.class,()->empty.daily(7002,ScopePath.parse(NODE),DAY));
        assertThrows(OperationsUnavailableException.class,()->empty.vehicles(7002,ScopePath.parse(NODE),DAY,TelemetryStatus.MISSING,null,50));
    }
}

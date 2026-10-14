package com.company.report.integration;

import com.company.report.App;
import com.company.report.access.adapter.in.*;
import com.company.report.access.adapter.out.PostgresScopeGrantReader;
import com.company.report.access.application.usecase.ReportAccessService;
import com.company.report.bootstrap.ActionListReadConfiguration;
import com.company.report.errorcase.adapter.in.ActionListController;
import com.company.report.errorcase.adapter.out.*;
import com.company.report.errorcase.application.port.ActionListQueryPort;
import com.company.report.errorcase.application.usecase.ActionListService;
import com.company.report.errorcase.domain.*;
import com.company.report.shared.ScopePath;
import com.company.report.shared.adapter.in.GlobalExceptionHandler;
import com.company.report.shared.application.OperationsUnavailableException;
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
import java.util.*;
import java.net.ServerSocket;
import java.util.concurrent.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(classes=App.class,webEnvironment=SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties="reports.api-tokens=self:7002,tree:7005,global:7036,none:999999")
@Testcontainers
class ActionListHttpIntegrationTest {
    @Container @ServiceConnection static final PostgreSQLContainer<?> DB=new PostgreSQLContainer<>("postgres:15-alpine")
            .withUsername("b2b_portal").withPassword("test").withCommand("postgres","-c","timezone=Pacific/Chatham")
            .withNetworkMode(System.getenv().getOrDefault("W4_TEST_NETWORK","bridge"));
    private static final String NODE="vn.xanh_ha_noi";
    @Autowired private TestRestTemplate http;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private ObjectMapper json;
    @BeforeEach void fixture() {
        jdbc.execute("TRUNCATE ops.error_case CASCADE");
        jdbc.update("DELETE FROM ops.dataset_revision WHERE dataset=?",ActionListDataset.NAME);
        jdbc.update("UPDATE authz.user_role_assignment SET active=true,revoked_at=NULL WHERE user_account_id=7005");
        new ResourceDatabasePopulator(new ClassPathResource("actionlist/scoped-cases.sql")).execute(jdbc.getDataSource());
    }
    private ResponseEntity<String> read(String token,Map<String,String> overrides) {
        var params=new LinkedHashMap<>(Map.of("scope_path",NODE));
        overrides.forEach((k,v)->{if(v==null) params.remove(k); else params.put(k,v);});
        var uri=UriComponentsBuilder.fromPath("/action-list");params.forEach(uri::queryParam);
        var headers=new HttpHeaders();if(token!=null) headers.setBearerAuth(token);
        return http.exchange(uri.build().encode().toUri(),HttpMethod.GET,new HttpEntity<>(headers),String.class);
    }
    private JsonNode ok(String token,Map<String,String> params) throws Exception {
        var response=read(token,params);assertEquals(HttpStatus.OK,response.getStatusCode(),response.getBody());
        assertEquals("no-store",response.getHeaders().getCacheControl());var result=json.readTree(response.getBody());
        assertTrue(result.path("meta").get("data_as_of").isNull());
        for(String field:List.of("revision","dataset_version")) assertEquals(0,result.path("meta").get(field).asLong());
        assertNotNull(Instant.parse(result.path("meta").get("read_transaction_started_at").asText()));
        assertNotNull(Instant.parse(result.path("meta").get("generated_at").asText()));return result;
    }
    private static List<String> ids(JsonNode rows) {var result=new ArrayList<String>();rows.forEach(r->result.add(r.get("id").asText()));return result;}
    private String cursor(Map<String,String> filters) throws Exception {
        var params=new HashMap<>(filters);params.put("page_size","1");return ok("tree",params).path("meta").get("next_cursor").asText();
    }

    @Test void authenticationScopeAndPrincipalCannotBeOverridden() throws Exception {
        for(String token:Arrays.asList(null,"bad")) assertEquals(HttpStatus.UNAUTHORIZED,read(token,Map.of()).getStatusCode());
        assertEquals(HttpStatus.FORBIDDEN,read("none",Map.of()).getStatusCode());
        for(String scope:List.of(NODE+".cau_giay",NODE+"_other","us.company"))
            assertEquals(HttpStatus.FORBIDDEN,read("self",Map.of("scope_path",scope,"caller","7036")).getStatusCode());
        assertEquals(List.of("case-a","case-b","case-c","case-d","case-k"),ids(ok("self",Map.of()).path("data")));
        assertEquals(6,ok("tree",Map.of()).path("data").size());
        assertEquals(List.of("case-g"),ids(ok("tree",Map.of("scope_path",NODE+".cau_giay")).path("data")));
        assertEquals(List.of("case-i"),ids(ok("global",Map.of("scope_path","us.company")).path("data")));
        assertEquals(HttpStatus.FORBIDDEN,read("tree",Map.of("scope_path","us.company")).getStatusCode());
        assertEquals(HttpStatus.UNPROCESSABLE_ENTITY,read("global",Collections.singletonMap("scope_path",null)).getStatusCode());
    }

    @Test void filtersClosedCasesAndNullableFieldsMatchCsv() throws Exception {
        var params=Map.of("status","NEW","severity","P1","assignee","alice","component","action-fixture","sort","CASE_ID");
        assertEquals(List.of("case-a","case-g"),ids(ok("tree",params).path("data")));
        var closed=ok("tree",Map.of("status","RESOLVED,WONT_FIX")).path("data");
        assertEquals(List.of("case-f","case-e"),ids(closed));assertTrue(closed.get(0).get("due_at").isNull());
        assertTrue(closed.get(0).get("assignee_user_id").isNull());assertEquals("operator",closed.get(1).get("resolved_by").asText());
        assertEquals("done, \"checked\"\nreview",closed.get(1).get("resolution_note").asText());
        assertEquals(8,ok("tree",Map.of("status","NEW,ACKNOWLEDGED,IN_PROGRESS,REOPENED,RESOLVED,WONT_FIX")).path("data").size());
        var headers=new HttpHeaders();headers.setBearerAuth("tree");
        var repeated=http.exchange("/action-list?scope_path="+NODE+"&status=RESOLVED&status=WONT_FIX",HttpMethod.GET,new HttpEntity<>(headers),String.class);
        assertEquals(HttpStatus.OK,repeated.getStatusCode());assertEquals(ids(closed),ids(json.readTree(repeated.getBody()).path("data")));
        var csv=http.exchange("/action-list/export.csv?scope_path="+NODE+"&status=NEW&severity=P1&assignee=alice&component=action-fixture&sort=CASE_ID",HttpMethod.GET,new HttpEntity<>(headers),String.class);
        assertEquals(HttpStatus.OK,csv.getStatusCode());
        assertEquals(List.of("case-a","case-g"),csv.getBody().lines().skip(1).map(s->s.split(",",2)[0].replace("\"","")).toList());
        assertEquals(0,ok("tree",Map.of("assignee","alice' OR true --")).path("data").size());
        assertEquals(0,ok("global",Map.of("scope_path","vn.empty")).path("data").size());
    }

    @Test void allSortsPageThroughMicrosecondTiesAndNullDeadlinesWithoutGaps() throws Exception {
        var expected=Map.of("CASE_ID",List.of("case-a","case-b","case-c","case-d","case-g","case-k"),
                "LAST_SEEN_DESC",List.of("case-a","case-b","case-g","case-c","case-d","case-k"),
                "DUE_AT",List.of("case-c","case-a","case-d","case-g","case-b","case-k"));
        for(String sort:expected.keySet()) {
            var found=new ArrayList<String>();String cursor=null;
            do {
                var params=new HashMap<>(Map.of("sort",sort,"page_size","1"));if(cursor!=null) params.put("cursor",cursor);
                var result=ok("tree",params);found.addAll(ids(result.path("data")));assertTrue(found.size()<=6);
                cursor=result.path("meta").get("next_cursor").isNull()?null:result.path("meta").get("next_cursor").asText();
            } while(cursor!=null);
            assertEquals(expected.get(sort),found);
        }
        assertEquals("2026-10-12T12:00:00.123456Z",ok("self",Map.of()).path("data").get(0).get("last_seen_at").asText());
    }

    @Test void cursorBindsEveryFilterAndEffectivePolicyWithCanonicalStatusOrder() throws Exception {
        String first=cursor(Map.of());
        for(var changed:List.of(Map.of("scope_path",NODE+".cau_giay"),Map.of("sort","DUE_AT"),Map.of("severity","P1"),
                Map.of("assignee","alice"),Map.of("component","action-fixture"),Map.of("status","NEW"))) {
            var params=new HashMap<>(changed);params.put("cursor",first);
            assertEquals(HttpStatus.UNPROCESSABLE_ENTITY,read("tree",params).getStatusCode());
        }
        assertEquals(HttpStatus.UNPROCESSABLE_ENTITY,read("self",Map.of("cursor",first)).getStatusCode());
        ok("global",Map.of("cursor",first,"page_size","2")); // Same effective subtree, no caller ID supplied by client.
        String canonical=cursor(Map.of("status","NEW,REOPENED","sort","CASE_ID"));
        assertEquals(List.of("case-d","case-g","case-k"),ids(ok("tree",Map.of("status","REOPENED,NEW,NEW","sort","CASE_ID","cursor",canonical)).path("data")));
        jdbc.update("UPDATE authz.user_role_assignment SET active=false,revoked_at=clock_timestamp() WHERE user_account_id=7005");
        assertEquals(HttpStatus.FORBIDDEN,read("tree",Map.of("cursor",first)).getStatusCode());
    }

    @Test void invalidFiltersScopeSizeSortAndMalformedCursorReturn422() {
        for(var params:List.of(Map.of("scope_path","VN"),Map.of("scope_path","vn."),Map.of("status",""),Map.of("status","NEW,"),
                Map.of("status","UNKNOWN"),Map.of("severity","P0"),Map.of("sort","id;drop"),Map.of("assignee"," "),
                Map.of("component","x".repeat(51)),Map.of("assignee","x".repeat(101)),Map.of("page_size","0"),
                Map.of("page_size","201"),Map.of("page_size","NaN"),Map.of("cursor",""),Map.of("cursor","bad"),Map.of("cursor","x".repeat(2049))))
            assertEquals(HttpStatus.UNPROCESSABLE_ENTITY,read("tree",params).getStatusCode(),params.toString());
    }

    @Test void maximumPageLooksAheadAndSupportsStringIdsWithDelimiters() throws Exception {
        jdbc.update("""
                INSERT INTO ops.error_case(id,fingerprint,source,component,error_category,error_code,title,severity,tenant_path)
                SELECT 'limit-'||lpad(g::text,4,'0'),md5(g::text),'TEST','limit-fixture','INFRA','CASE','case','P2',?::ltree
                FROM generate_series(1,201) g
                """,NODE);
        var first=ok("self",Map.of("component","limit-fixture","sort","CASE_ID","page_size","200"));assertEquals(200,first.path("data").size());
        var last=ok("self",Map.of("component","limit-fixture","sort","CASE_ID","page_size","200","cursor",first.path("meta").get("next_cursor").asText()));
        assertEquals(List.of("limit-0201"),ids(last.path("data")));assertTrue(last.path("meta").get("next_cursor").isNull());
        jdbc.update("UPDATE ops.error_case SET id=? WHERE id='case-a'","case-|\"đ");
        var ids=walkDefault();assertEquals(6,new HashSet<>(ids).size());assertTrue(ids.contains("case-|\"đ"));
    }
    private List<String> walkDefault() throws Exception {
        var result=new ArrayList<String>();String cursor=null;
        do {
            var params=new HashMap<>(Map.of("component","action-fixture","page_size","1"));if(cursor!=null) params.put("cursor",cursor);
            var page=ok("tree",params);result.addAll(ids(page.path("data")));assertTrue(result.size()<=6);
            cursor=page.path("meta").get("next_cursor").isNull()?null:page.path("meta").get("next_cursor").asText();
        } while(cursor!=null);
        return result;
    }

    @Test void grantsAndCaseRowsUseOneReadOnlySnapshotDuringConcurrentChanges() throws Exception {
        var access=new ReportAccessService(new PostgresScopeGrantReader(jdbc),Clock.systemUTC());
        var db=new PostgresActionListQueryAdapter(jdbc,5);var pinned=new CountDownLatch(1);var changed=new CountDownLatch(1);
        ActionListQueryPort paused=(query,after,size)->{
            assertEquals("on",jdbc.queryForObject("SHOW transaction_read_only",String.class));
            assertEquals("repeatable read",jdbc.queryForObject("SHOW transaction_isolation",String.class));pinned.countDown();
            try {if(!changed.await(10,TimeUnit.SECONDS)) throw new AssertionError("writer did not finish");}
            catch(InterruptedException ex){Thread.currentThread().interrupt();throw new AssertionError(ex);}return db.page(query,after,size);
        };
        var reader=new PostgresActionListReader(jdbc,access,new ActionListService(paused),new ActionListCursorCodec(json));
        var workers=Executors.newSingleThreadExecutor();
        try {
            var result=workers.submit(()->reader.read(7005,ScopePath.parse(NODE),new ActionListFilters(null,null,null,null,null),null,200));
            assertTrue(pinned.await(10,TimeUnit.SECONDS));
            var tx=new org.springframework.transaction.support.TransactionTemplate(new org.springframework.jdbc.datasource.DataSourceTransactionManager(jdbc.getDataSource()));
            tx.executeWithoutResult(status->{jdbc.update("UPDATE ops.error_case SET assignee_user_id='changed' WHERE id='case-a'");
            jdbc.update("DELETE FROM ops.error_case WHERE id='case-b'");
            jdbc.update("UPDATE authz.user_role_assignment SET active=false,revoked_at=clock_timestamp() WHERE user_account_id=7005");
            new com.company.report.shared.adapter.out.PostgresDatasetRevisionWriter(jdbc).bump(ActionListDataset.NAME,ActionListDataset.PARTITION);});
            changed.countDown();var read=result.get(10,TimeUnit.SECONDS);assertEquals(6,read.items().size());
            assertEquals("alice",read.items().get(0).getAssigneeUserId());assertEquals(0,read.version().revision());
            assertEquals(1,reader.read(7036,ScopePath.parse(NODE),new ActionListFilters(null,null,null,null,null),null,200).version().revision());
            assertEquals(HttpStatus.FORBIDDEN,read("tree",Map.of()).getStatusCode());
        } finally {changed.countDown();workers.shutdownNow();}
    }

    @Test void timeoutRefusedConnectionAndMissingDatasourceUseSanitized503() throws Exception {
        try(var lock=jdbc.getDataSource().getConnection()) {
            lock.setAutoCommit(false);try(var statement=lock.createStatement()) {
                statement.execute("LOCK ops.error_case IN ACCESS EXCLUSIVE MODE");var response=read("self",Map.of());
                assertEquals(HttpStatus.SERVICE_UNAVAILABLE,response.getStatusCode());assertFalse(response.getBody().contains("SELECT"));
            } finally {lock.rollback();}
        }
        int port;try(var socket=new ServerSocket(0)){port=socket.getLocalPort();}
        var dead=new JdbcTemplate(new DriverManagerDataSource("jdbc:postgresql://127.0.0.1:"+port+"/missing?connectTimeout=1","outage-user","outage-secret"));
        var access=new ReportAccessService(new PostgresScopeGrantReader(jdbc),Clock.systemUTC());var config=new ActionListReadConfiguration();
        var mvc=MockMvcBuilders.standaloneSetup(new ActionListController(config.actionListReader(Optional.of(dead),access,json)))
                .setControllerAdvice(new AccessExceptionHandler(),new GlobalExceptionHandler()).addFilters(new ReportCallerFilter("self:7002",json)).build();
        var response=mvc.perform(get("/action-list").header("Authorization","Bearer self").param("scope_path",NODE))
                .andExpect(status().isServiceUnavailable()).andReturn();
        for(String secret:List.of("outage-user","outage-secret","jdbc:","SELECT"))assertFalse(response.getResponse().getContentAsString().contains(secret));
        assertThrows(OperationsUnavailableException.class,()->config.actionListReader(Optional.empty(),access,json)
                .read(7002,ScopePath.parse(NODE),new ActionListFilters(null,null,null,null,null),null,50));
    }
}

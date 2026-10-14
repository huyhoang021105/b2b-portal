package com.company.report.integration;

import com.company.report.App;
import com.company.report.errorcase.application.usecase.ErrorCaseCommandService;
import com.company.report.errorcase.domain.*;
import com.company.report.shared.ScopePath;
import com.fasterxml.jackson.databind.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.*;
import java.net.URI;
import java.net.http.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(classes=App.class,webEnvironment=SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties={"reports.api-tokens=reader:7002,writer:7005,global:7036,none:999999", "operations.error-case-token=operator"})
@Testcontainers
class ActionListWriteIntegrationTest {
    @Container @ServiceConnection static final PostgreSQLContainer<?> DB=new PostgreSQLContainer<>("postgres:15-alpine")
            .withUsername("b2b_portal").withPassword("test")
            .withNetworkMode(System.getenv().getOrDefault("W4_TEST_NETWORK","bridge"));
    private static final String NODE="vn.xanh_ha_noi", WRITE="report:error-case:write";
    @LocalServerPort private int port;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private ObjectMapper json;
    @Autowired private ErrorCaseCommandService commands;
    private final HttpClient http=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    @BeforeEach void fixture() {
        jdbc.execute("TRUNCATE ops.error_case CASCADE");
        jdbc.update("DELETE FROM ops.dataset_revision WHERE dataset=?",ActionListDataset.NAME);
        jdbc.update("DELETE FROM authz.user_permission_grant WHERE permission_code=?",WRITE);
        jdbc.update("INSERT INTO authz.permission(permission_code,namespace,resource,action,description,name) "
                +"VALUES (?,'report','error-case','write','test','test') ON CONFLICT DO NOTHING",WRITE);
        jdbc.update("UPDATE authz.user_role_assignment SET active=true,revoked_at=NULL WHERE user_account_id=7005");
        new ResourceDatabasePopulator(new ClassPathResource("actionlist/scoped-cases.sql")).execute(jdbc.getDataSource());
        grant(500001,7005,"ALLOW",NODE);grant(500002,7036,"ALLOW","vn");
    }
    private void grant(long id,long user,String effect,String scope) {
        jdbc.update("INSERT INTO authz.user_permission_grant(id,country_code,user_account_id,permission_code,effect,"
                +"scope_tenant_path,granted_by,active) VALUES (?,'vn',?,?,?,?::ltree,7036,true)",id,user,WRITE,effect,scope);
    }
    private HttpResponse<String> send(String method,String path,String token,String body,UUID key) throws Exception {
        var request=HttpRequest.newBuilder(URI.create("http://127.0.0.1:"+port+path)).timeout(Duration.ofSeconds(15));
        if(token!=null) request.header("Authorization","Bearer "+token);
        if(key!=null) request.header("Idempotency-Key",key.toString());
        request.header("Content-Type","application/json").method(method,body==null?HttpRequest.BodyPublishers.noBody():HttpRequest.BodyPublishers.ofString(body));
        return http.send(request.build(),HttpResponse.BodyHandlers.ofString());
    }
    private HttpResponse<String> patch(String id,String token,String scope,String body,UUID key) throws Exception {
        return send("PATCH","/action-list/"+id+(scope==null?"":"?scope_path="+scope),token,body,key);
    }
    private JsonNode ok(HttpResponse<String> response) throws Exception {
        assertEquals(200,response.statusCode(),response.body());assertEquals("no-store",response.headers().firstValue("cache-control").orElseThrow());
        return json.readTree(response.body());
    }
    private JsonNode list() throws Exception {return ok(send("GET","/action-list?scope_path="+NODE+"&page_size=1","writer",null,null));}
    private long revision() {return jdbc.queryForObject("SELECT coalesce(sum(revision),0) FROM ops.dataset_revision WHERE dataset=?",Long.class,ActionListDataset.NAME);}
    private int count(String table) {return jdbc.queryForObject("SELECT count(*) FROM ops."+table,Integer.class);}
    private String state(String id) {return jdbc.queryForObject("SELECT status FROM ops.error_case WHERE id=?",String.class,id);}

    @Test void authWritePermissionCaseScopeDenyAndMissingCaseAreChecked() throws Exception {
        String body="{\"status\":\"ACKNOWLEDGED\"}";
        for(String token:Arrays.asList(null,"bad","operator")) assertEquals(401,patch("case-a",token,NODE,body,UUID.randomUUID()).statusCode());
        assertEquals(403,patch("case-a","reader",NODE,body,UUID.randomUUID()).statusCode());
        assertEquals(404,patch("absent","reader",NODE,body,UUID.randomUUID()).statusCode());
        assertEquals(403,patch("case-h","writer",NODE,body,UUID.randomUUID()).statusCode());
        assertEquals(403,patch("case-i","global","us.company",body,UUID.randomUUID()).statusCode());
        assertEquals(403,patch("case-a","writer",NODE+".cau_giay",body,UUID.randomUUID()).statusCode());
        grant(500003,7005,"DENY",NODE+".cau_giay");
        assertEquals(403,patch("case-g","writer",NODE,body,UUID.randomUUID()).statusCode());
        jdbc.update("UPDATE ops.error_case SET tenant_path=NULL WHERE id='case-a'");
        assertEquals(403,patch("case-a","writer",NODE,body,UUID.randomUUID()).statusCode());
        assertEquals(0,count("error_case_audit"));assertEquals(0,count("error_case_command"));assertEquals(0,revision());
    }
    @Test void selfOnlyReadScopeStillRestrictsBroadWriteGrant() throws Exception {
        grant(500003,7002,"ALLOW","vn");
        assertEquals(403,patch("case-g","reader",NODE,"{\"status\":\"ACKNOWLEDGED\"}",UUID.randomUUID()).statusCode());
        ok(patch("case-a","reader",NODE,"{\"status\":\"ACKNOWLEDGED\"}",UUID.randomUUID()));assertEquals(1,revision());
    }
    @Test void stateAuditServerActorMetadataCsvAndCursorChangeTogether() throws Exception {
        var before=list();assertEquals(0,before.path("meta").get("revision").asLong());assertTrue(before.path("meta").get("data_as_of").isNull());
        String cursor=before.path("meta").get("next_cursor").asText();
        var result=ok(patch("case-a","writer",NODE,"{\"status\":\"RESOLVED\",\"assignee_user_id\":\"oncall\","
                +"\"resolution_note\":\"checked\",\"actor\":\"spoof\"}",UUID.randomUUID()));
        assertEquals("RESOLVED",result.get("status").asText());assertEquals("user-account:7005",result.get("resolved_by").asText());
        assertEquals("user-account:7005",jdbc.queryForObject("SELECT actor FROM ops.error_case_audit",String.class));
        assertEquals("oncall",result.get("assignee_user_id").asText());assertEquals(1,revision());
        var meta=list().path("meta");assertEquals(1,meta.get("revision").asLong());assertEquals(1,meta.get("dataset_version").asLong());
        assertEquals(jdbc.queryForObject("SELECT committed_at FROM ops.dataset_revision",java.sql.Timestamp.class).toInstant(),Instant.parse(meta.get("data_as_of").asText()));
        assertEquals(422,send("GET","/action-list?scope_path="+NODE+"&cursor="+cursor,"writer",null,null).statusCode());
        var csv=send("GET","/action-list/export.csv?scope_path="+NODE+"&status=RESOLVED","writer",null,null);assertEquals(200,csv.statusCode());
        var manifest=json.readTree(Base64.getUrlDecoder().decode(csv.headers().firstValue("X-Export-Manifest").orElseThrow()));
        assertEquals(1,manifest.get("revision").asLong());assertEquals(meta.get("data_as_of"),manifest.get("data_as_of"));
    }
    @Test void retryAndNoOpDoNotBumpButRetryAfterRevocationIsForbidden() throws Exception {
        UUID key=UUID.randomUUID();String body="{\"status\":\"ACKNOWLEDGED\"}";
        String first=ok(patch("case-a","writer",NODE,body,key)).toString();
        assertEquals(first,ok(patch("case-a","writer",NODE,body,key)).toString());
        ok(patch("case-a","writer",NODE,body,UUID.randomUUID()));assertEquals(1,revision());assertEquals(1,count("error_case_audit"));
        assertEquals(409,patch("case-a","writer",NODE,"{\"status\":\"RESOLVED\"}",key).statusCode());
        jdbc.update("UPDATE authz.user_permission_grant SET active=false,revoked_at=clock_timestamp() WHERE user_account_id=7005");
        assertEquals(403,patch("case-a","writer",NODE,body,key).statusCode());assertEquals(1,revision());
    }
    @Test void explicitNullClearsFieldsAndClosedCaseTransitionsRemain409() throws Exception {
        ok(patch("case-a","writer",NODE,"{\"status\":\"NEW\",\"assignee_user_id\":null,\"resolution_note\":null}",UUID.randomUUID()));
        assertNull(jdbc.queryForObject("SELECT assignee_user_id FROM ops.error_case WHERE id='case-a'",String.class));
        assertEquals(409,patch("case-e","writer",NODE,"{\"status\":\"IN_PROGRESS\"}",UUID.randomUUID()).statusCode());
        assertEquals(1,revision());
    }
    @Test void malformedScopeBodyAndKeyHaveNoWrites() throws Exception {
        for(String scope:Arrays.asList(null,"VN","vn.")) assertEquals(422,patch("case-a","writer",scope,"{\"status\":\"NEW\"}",UUID.randomUUID()).statusCode());
        for(String body:List.of("{}","{\"status\":\"BAD\"}","{\"status\":\"NEW\",\"resolution_note\":\""+"x".repeat(4001)+"\"}"))
            assertEquals(422,patch("case-a","writer",NODE,body,UUID.randomUUID()).statusCode());
        assertEquals(422,patch("case-a","writer",NODE,"{\"status\":\"NEW\"}",null).statusCode());assertEquals(0,revision());
    }
    @Test void concurrentRetriesCreateOneAuditAndPermissionIsReadAfterCaseLock() throws Exception {
        var pool=Executors.newFixedThreadPool(4);UUID key=UUID.randomUUID();String body="{\"status\":\"ACKNOWLEDGED\"}";
        try {
            var tasks=new ArrayList<Callable<HttpResponse<String>>>();for(int i=0;i<8;i++) tasks.add(()->patch("case-a","writer",NODE,body,key));
            for(var result:pool.invokeAll(tasks)) ok(result.get());assertEquals(1,revision());assertEquals(1,count("error_case_audit"));
            try(var connection=jdbc.getDataSource().getConnection()) {
                connection.setAutoCommit(false);try(var statement=connection.createStatement()) {
                    statement.execute("SELECT id FROM ops.error_case WHERE id='case-b' FOR UPDATE");
                    var pending=pool.submit(()->patch("case-b","writer",NODE,"{\"status\":\"IN_PROGRESS\"}",UUID.randomUUID()));
                    long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(3);boolean waiting=false;
                    while(System.nanoTime()<deadline) {
                        waiting=jdbc.queryForObject("SELECT EXISTS(SELECT 1 FROM pg_stat_activity WHERE wait_event_type='Lock' "
                                +"AND query LIKE '%ops.error_case WHERE id =%FOR UPDATE%')",Boolean.class);
                        if(waiting) break;Thread.sleep(20);
                    }
                    assertTrue(waiting,"PATCH should be waiting on the case row before reading permission");
                    jdbc.update("UPDATE authz.user_permission_grant SET active=false,revoked_at=clock_timestamp() WHERE user_account_id=7005");
                    connection.commit();assertEquals(403,pending.get(10,TimeUnit.SECONDS).statusCode());
                } finally {connection.rollback();}
            }
            assertEquals("ACKNOWLEDGED",state("case-b"));assertEquals(1,revision());
        } finally {pool.shutdownNow();}
    }
    @Test void rowLockTimeoutIsSanitized503WithNoPartialWrites() throws Exception {
        try(var connection=jdbc.getDataSource().getConnection()) {
            connection.setAutoCommit(false);
            try(var statement=connection.createStatement()) {
                statement.execute("SELECT id FROM ops.error_case WHERE id='case-a' FOR UPDATE");
                var response=patch("case-a","writer",NODE,"{\"status\":\"ACKNOWLEDGED\"}",UUID.randomUUID());
                assertEquals(503,response.statusCode());assertFalse(response.body().contains("SELECT"));
            } finally {connection.rollback();}
        }
        assertEquals("NEW",state("case-a"));assertEquals(0,revision());assertEquals(0,count("error_case_command"));
    }
    @Test void auditOrLedgerFailureRollsBackCaseCommandAndVersion() throws Exception {
        for(String table:List.of("error_case_audit","dataset_revision")) {
            jdbc.execute("CREATE FUNCTION ops.reject_write() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN RAISE EXCEPTION 'write failed'; END $$");
            jdbc.execute("CREATE TRIGGER reject_write BEFORE INSERT ON ops."+table+" FOR EACH ROW EXECUTE FUNCTION ops.reject_write()");
            try {
                assertEquals(500,patch("case-a","writer",NODE,"{\"status\":\"ACKNOWLEDGED\"}",UUID.randomUUID()).statusCode());
                assertEquals("NEW",state("case-a"));assertEquals(0,count("error_case_command"));assertEquals(0,count("error_case_audit"));assertEquals(0,revision());
            } finally {jdbc.execute("DROP TRIGGER reject_write ON ops."+table);jdbc.execute("DROP FUNCTION ops.reject_write()");}
        }
    }
    @Test void occurrenceReopenAndLegacyOperatorWritesShareTheLedger() throws Exception {
        var occurrence=new ErrorOccurrence(UUID.randomUUID(),Instant.parse("2026-10-13T00:00:00Z"),Instant.now(),NODE,
                "VEHICLE_COMMAND","test","failed","job","1",ErrorSeverity.P1,null,null,3);
        raw(occurrence);assertTrue(commands.accept(occurrence));assertEquals(1,revision());assertFalse(commands.accept(occurrence));assertEquals(1,revision());
        String id=jdbc.queryForObject("SELECT id FROM ops.error_case WHERE component='test'",String.class);
        assertEquals(200,send("PATCH","/error-cases/"+id,"operator","{\"status\":\"RESOLVED\"}",UUID.randomUUID()).statusCode());assertEquals(2,revision());
        var next=new ErrorOccurrence(UUID.randomUUID(),occurrence.occurredAt(),Instant.now(),NODE,
                "VEHICLE_COMMAND","test","failed","job","1",ErrorSeverity.P1,null,null,3);
        raw(next);assertTrue(commands.accept(next));assertEquals("REOPENED",state(id));assertEquals(3,revision());
        assertEquals(403,commandsForbidden(id));
    }
    @Test void distinctConcurrentCommandsSerializeWithoutLosingRevisions() throws Exception {
        var pool=Executors.newFixedThreadPool(4);
        try {
            var tasks=new ArrayList<Callable<HttpResponse<String>>>();
            for(int i=0;i<8;i++) {
                String body="{\"status\":\"ACKNOWLEDGED\",\"resolution_note\":\"note-"+i+"\"}";
                String id=i%2==0?"case-a":"case-g";
                tasks.add(()->patch(id,"writer",NODE,body,UUID.randomUUID()));
            }
            for(var result:pool.invokeAll(tasks)) ok(result.get());
            assertEquals(8,revision());assertEquals(8,count("error_case_audit"));assertEquals(8,count("error_case_command"));
        } finally {pool.shutdownNow();}
    }
    @Test void retryDoesNotLeakSavedTenantAfterCaseMovesOutsideOldScope() throws Exception {
        UUID key=UUID.randomUUID();String body="{\"status\":\"ACKNOWLEDGED\"}";
        ok(patch("case-g","writer",NODE,body,key));
        jdbc.update("UPDATE ops.error_case SET tenant_path=?::ltree WHERE id='case-g'",NODE);
        // Current case is in the requested node, but saved result belonged to the former child node.
        grant(500003,7005,"DENY",NODE+".cau_giay");
        assertEquals(403,patch("case-g","writer",NODE,body,key).statusCode());assertEquals(1,revision());
    }
    private void raw(ErrorOccurrence occurrence) {
        jdbc.update("INSERT INTO ops.ingest_event(event_id,occurred_at,event_type,tenant_path,payload) VALUES (?,?,'ops.error',?::ltree,'{}'::jsonb)",
                occurrence.eventId(),java.sql.Timestamp.from(occurrence.occurredAt()),occurrence.tenantPath());
    }
    private int commandsForbidden(String id) throws Exception {
        return patch(id,"reader",NODE,"{\"status\":\"ACKNOWLEDGED\"}",UUID.randomUUID()).statusCode();
    }
}

package com.company.report.integration;

import com.company.report.App;
import com.company.report.bootstrap.RequestReportConfiguration;
import com.company.report.access.adapter.in.*;
import com.company.report.access.adapter.out.PostgresScopeGrantReader;
import com.company.report.access.application.usecase.ReportAccessService;
import com.company.report.requestreport.adapter.in.RequestReportController;
import com.company.report.shared.adapter.in.GlobalExceptionHandler;
import com.company.report.requestreport.domain.RequestReportQuery;
import com.company.report.access.domain.ScopeFilter;
import com.company.report.shared.ScopePath;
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
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.util.UriComponentsBuilder;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.*;
import java.time.Instant;
import java.time.Clock;
import java.net.ServerSocket;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(classes=App.class,webEnvironment=SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties="reports.api-tokens=self:7002,tree:7005,global:7036,none:999999")
@Testcontainers
class RequestReportHttpIntegrationTest {
    @Container @ServiceConnection static final PostgreSQLContainer<?> DB = new PostgreSQLContainer<>("postgres:15-alpine")
            .withUsername("b2b_portal").withPassword("test").withCommand("postgres","-c","timezone=Pacific/Chatham")
            .withNetworkMode(System.getenv().getOrDefault("W4_TEST_NETWORK","bridge"));
    private static final String NODE = "vn.xanh_ha_noi", FROM = "2026-09-21T19:00:00Z", TO = "2026-09-21T21:00:00Z";
    private static final List<String> PATHS = List.of("/reports/requests/hourly","/requests/top-errors");
    @Autowired private TestRestTemplate http;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private ObjectMapper json;

    @BeforeEach void fixture() {
        jdbc.execute("TRUNCATE ops.request_log");
        jdbc.update("UPDATE authz.user_role_assignment SET active=true, revoked_at=NULL WHERE user_account_id=7005");
        new ResourceDatabasePopulator(new ClassPathResource("requestreport/scoped-requests.sql")).execute(jdbc.getDataSource());
    }
    private ResponseEntity<String> read(String path, String token, Map<String,String> overrides) {
        var params = new LinkedHashMap<>(Map.of("scope_path",NODE,"from",FROM,"to",TO));
        overrides.forEach((k,v) -> { if (v == null) params.remove(k); else params.put(k,v); });
        var uri = UriComponentsBuilder.fromPath(path); params.forEach(uri::queryParam);
        var headers = new HttpHeaders(); if (token != null) headers.setBearerAuth(token);
        return http.exchange(uri.build().encode().toUri(),HttpMethod.GET,new HttpEntity<>(headers),String.class);
    }
    private JsonNode ok(String path, String token, Map<String,String> params) throws Exception {
        var response = read(path,token,params); assertEquals(HttpStatus.OK,response.getStatusCode(),response.getBody());
        assertEquals("no-store",response.getHeaders().getCacheControl());
        var result = json.readTree(response.getBody());
        assertNotNull(Instant.parse(result.path("meta").get("data_as_of").asText()));
        assertTrue(result.path("meta").get("revision").asLong()>0);
        assertTrue(result.path("meta").get("next_cursor").isNull());
        assertNotNull(Instant.parse(result.path("meta").get("generated_at").asText()));
        return result.path("data");
    }

    @Test void realApplicationChecksAuthenticationScopeAndRevocationOnBothPaths() throws Exception {
        for (String path : PATHS) {
            for (String token : Arrays.asList(null,"bad")) assertEquals(HttpStatus.UNAUTHORIZED,read(path,token,Map.of()).getStatusCode());
            assertEquals(HttpStatus.FORBIDDEN,read(path,"none",Map.of()).getStatusCode());
            for (String scope : List.of(NODE + ".cau_giay",NODE + "_other","us.company"))
                assertEquals(HttpStatus.FORBIDDEN,read(path,"self",Map.of("scope_path",scope,"caller","7036")).getStatusCode());
            assertEquals(1,ok(path,"global",Map.of("scope_path","us.company")).size());
            assertEquals(HttpStatus.UNPROCESSABLE_ENTITY,read(path,"global",Collections.singletonMap("scope_path",null)).getStatusCode());
        }
        jdbc.update("UPDATE authz.user_role_assignment SET active=false, revoked_at=clock_timestamp() WHERE user_account_id=7005");
        for (String path : PATHS) assertEquals(HttpStatus.FORBIDDEN,read(path,"tree",Map.of()).getStatusCode());
    }

    @Test void scopedHourlyJsonPreservesFractionsTimezoneAndHalfOpenWindow() throws Exception {
        var filters = Map.of("component","fleet","route","/vehicles");
        var own = ok(PATHS.get(0),"self",filters); assertEquals(2,own.size());
        var first = own.get(0); assertEquals(FROM,first.get("bucket_hour").asText());
        assertEquals(3,first.get("total_requests").asLong()); assertEquals(2,first.get("error_count").asLong());
        assertEquals(66.67,first.get("error_rate_pct").asDouble(),1e-9);
        assertEquals(92.9,first.get("p95_duration_ms").asDouble(),1e-9);
        assertEquals(99.38,first.get("p99_duration_ms").asDouble(),1e-9);
        assertEquals(1,first.get("timeout_count").asLong());
        assertEquals(1,first.get("server_error_5xx").asLong()); assertEquals(0,first.get("client_error_4xx").asLong());
        var tree = ok(PATHS.get(0),"tree",filters); assertEquals(6,tree.get(0).get("total_requests").asLong());
        assertEquals(tree,ok(PATHS.get(0),"global",filters));
        assertEquals(0,ok(PATHS.get(0),"global",Map.of("scope_path","vn.empty")).size());
    }

    @Test void topErrorsJsonUsesWholeRouteDenominatorAndBoundFilters() throws Exception {
        var rows = ok(PATHS.get(1),"tree",Map.of("component","fleet","route","/vehicles","limit","1"));
        assertEquals(1,rows.size()); assertEquals("BAD",rows.get(0).get("error_code").asText());
        assertEquals(7,rows.get(0).get("total_requests").asLong());
        assertEquals(28.57,rows.get(0).get("error_rate_pct").asDouble(),1e-9);
        var all = ok(PATHS.get(1),"self",Map.of("route","/vehicles"));
        assertTrue(all.get(1).get("error_code").isNull());
        assertEquals(0,ok(PATHS.get(1),"tree",Map.of("component","gateway")).size());
        for (String path : PATHS) assertEquals(0,ok(path,"tree",Map.of("route","/vehicles' OR true --")).size());
    }

    @Test void invalidMissingAndOversizedParametersReturn422() {
        for (String path : PATHS) {
            for (String field : List.of("from","to","scope_path"))
                assertEquals(HttpStatus.UNPROCESSABLE_ENTITY,read(path,"tree",Collections.singletonMap(field,null)).getStatusCode());
            for (var params : List.of(Map.of("from","garbage"),Map.of("to",FROM),Map.of("to","2026-11-01T00:00:00Z"),
                    Map.of("scope_path","VN"),Map.of("scope_path","vn."),Map.of("component"," "),Map.of("route",""),
                    Map.of("component","x".repeat(51)),Map.of("route","x".repeat(256))))
                assertEquals(HttpStatus.UNPROCESSABLE_ENTITY,read(path,"tree",params).getStatusCode(),params.toString());
        }
        for (String limit : List.of("0","101","2147483648","NaN"))
            assertEquals(HttpStatus.UNPROCESSABLE_ENTITY,read(PATHS.get(1),"tree",Map.of("limit",limit)).getStatusCode());
    }

    @Test void rowCapRejectsTruncationAndDatabaseLockReturnsSanitized503() throws Exception {
        jdbc.update("""
                INSERT INTO ops.request_log(occurred_at,country_code,tenant_path,request_id,http_method,
                    route_template,http_status,duration_ms,outcome,component)
                SELECT ?::timestamptz,'vn',?::ltree,gen_random_uuid(),'GET','/'||g,200,1,'SUCCESS','cap'
                FROM generate_series(1,1001) g
                """,FROM,NODE);
        assertEquals(HttpStatus.UNPROCESSABLE_ENTITY,read(PATHS.get(0),"self",Map.of("component","cap")).getStatusCode());
        jdbc.update("DELETE FROM ops.request_log WHERE component='cap' AND route_template='/1001'");
        assertEquals(1000,json.readTree(read(PATHS.get(0),"self",Map.of("component","cap")).getBody()).path("data").size());
        try (var connection = jdbc.getDataSource().getConnection()) {
            connection.setAutoCommit(false);
            try (var statement = connection.createStatement()) {
                statement.execute("LOCK ops.request_log IN ACCESS EXCLUSIVE MODE");
                for (String path : PATHS) {
                    var response = read(path,"self",Map.of()); assertEquals(HttpStatus.SERVICE_UNAVAILABLE,response.getStatusCode());
                    assertFalse(response.getBody().contains("SELECT")); assertFalse(response.getBody().contains("ops.request_log"));
                }
            } finally { connection.rollback(); }
        }
    }

    @Test void absentDataSourceFailsRatherThanReportingEmptyData() {
        var service = new RequestReportConfiguration().requestReportService(Optional.empty());
        var query = new RequestReportQuery(Instant.parse(FROM),Instant.parse(TO),new ScopeFilter(ScopePath.parse(NODE),false),null,null);
        assertThrows(OperationsUnavailableException.class,() -> service.hourly(query));
        assertThrows(OperationsUnavailableException.class,() -> service.topErrors(query,20));
    }

    @Test void refusedDatabaseConnectionDuringGrantsOrQueryUses503WithoutSqlOrCredentials() throws Exception {
        int port; try (var socket = new ServerSocket(0)) { port = socket.getLocalPort(); }
        var dead = new JdbcTemplate(new DriverManagerDataSource("jdbc:postgresql://127.0.0.1:" + port
                + "/missing?connectTimeout=1","outage-user","outage-secret"));
        var service = new RequestReportConfiguration().requestReportService(Optional.of(dead));
        var liveAccess = new ReportAccessService(new PostgresScopeGrantReader(jdbc),Clock.systemUTC());
        var deadAccess = new ReportAccessService(new PostgresScopeGrantReader(dead),Clock.systemUTC());
        for (var access : List.of(liveAccess,deadAccess)) {
            var mvc = MockMvcBuilders.standaloneSetup(new RequestReportController(new com.company.report.requestreport.adapter.out.PostgresRequestReportReader(
                    dead,access,service,new com.company.report.shared.adapter.out.PostgresDatasetVersionReader(dead),
                    new com.company.report.shared.adapter.out.NoReportCache(),json)))
                    .setControllerAdvice(new AccessExceptionHandler(),new GlobalExceptionHandler())
                    .addFilters(new ReportCallerFilter("self:7002",json)).build();
            for (String path : PATHS) {
                var result = mvc.perform(get(path).header("Authorization","Bearer self").param("scope_path",NODE)
                        .param("from",FROM).param("to",TO)).andExpect(status().isServiceUnavailable()).andReturn();
                var body = result.getResponse().getContentAsString();
                for (String sensitive : List.of("outage-user","outage-secret","jdbc:","SELECT","ops.request_log"))
                    assertFalse(body.contains(sensitive));
            }
        }
    }
}

package com.company.report.integration;

import com.company.report.access.adapter.in.AccessExceptionHandler;
import com.company.report.access.adapter.in.ReportCallerFilter;
import com.company.report.access.adapter.out.PostgresScopeGrantReader;
import com.company.report.access.application.usecase.ReportAccessService;
import com.company.report.errorcase.adapter.in.ActionListCsvController;
import com.company.report.errorcase.adapter.out.PostgresActionListExportAdapter;
import com.company.report.errorcase.adapter.out.PostgresActionListQueryAdapter;
import com.company.report.errorcase.application.port.ActionListQueryPort;
import com.company.report.errorcase.application.usecase.ActionListExportService;
import com.company.report.errorcase.domain.*;
import com.company.report.shared.ScopePath;
import com.company.report.shared.adapter.in.GlobalExceptionHandler;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.*;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.*;
import java.nio.file.*;
import java.net.ServerSocket;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@Testcontainers
class ActionListCsvExportIntegrationTest {
    @Container static final PostgreSQLContainer<?> DB = new PostgreSQLContainer<>("postgres:15-alpine")
            .withUsername("b2b_portal").withPassword("test")
            .withNetworkMode(System.getenv().getOrDefault("W4_TEST_NETWORK", "bridge"));
    private static final String NODE = "vn.xanh_ha_noi";
    private static final ObjectMapper JSON = new ObjectMapper().findAndRegisterModules();
    private static final ActionListExportLimits DEFAULT = new ActionListExportLimits(10_000,8_388_608,Duration.ofSeconds(30),Duration.ofSeconds(5));
    private static JdbcTemplate jdbc;
    private static ReportAccessService access;
    private static PostgresActionListQueryAdapter queries;
    private MockMvc mvc;

    @BeforeAll static void migrate() {
        jdbc = MockFleetEvents.migrate(DB);
        access = new ReportAccessService(new PostgresScopeGrantReader(jdbc),Clock.fixed(Instant.parse("2026-10-13T08:00:00Z"),ZoneOffset.UTC));
        queries = new PostgresActionListQueryAdapter(jdbc,5);
    }

    @BeforeEach void resetOwnTestDatabase() {
        jdbc.execute("TRUNCATE ops.error_case CASCADE");
        jdbc.update("UPDATE authz.user_role_assignment SET active=true, revoked_at=NULL, revoked_by=NULL, effective_until=NULL WHERE user_account_id IN (7002,7005)");
        new ResourceDatabasePopulator(new ClassPathResource("actionlist/scoped-cases.sql")).execute(jdbc.getDataSource());
        mvc = api(DEFAULT,queries);
    }

    private static MockMvc api(ActionListExportLimits limits, ActionListQueryPort port) {
        var service = new ActionListExportService(new PostgresActionListExportAdapter(jdbc,access,port,limits));
        return MockMvcBuilders.standaloneSetup(new ActionListCsvController(service,limits,JSON))
                .setControllerAdvice(new AccessExceptionHandler(),new GlobalExceptionHandler())
                .addFilters(new ReportCallerFilter("self:7002,tree:7005,global:7036,none:999999",JSON)).build();
    }
    private static MockHttpServletRequestBuilder request(String token, String node) {
        return get("/action-list/export.csv").header("Authorization","Bearer " + token).param("scope_path",node);
    }
    private static JsonNode manifest(MvcResult response) throws Exception {
        return JSON.readTree(Base64.getUrlDecoder().decode(response.getResponse().getHeader("X-Export-Manifest")));
    }
    private static List<String> ids(MvcResult response) throws Exception {
        String csv = response.getResponse().getContentAsString();
        // Fixtures used by these scope/count assertions have no multiline note; parser round-trip is separate.
        return csv.lines().skip(1).map(line -> line.split(",",2)[0].replace("\"","")).toList();
    }

    @Test void authenticationAndScopeAreCheckedOnEveryExport() throws Exception {
        mvc.perform(get("/action-list/export.csv")).andExpect(status().isUnauthorized());
        mvc.perform(request("bad",NODE)).andExpect(status().isUnauthorized());
        mvc.perform(request("none",NODE)).andExpect(status().isForbidden());
        mvc.perform(request("self",NODE + ".cau_giay")).andExpect(status().isForbidden());
        mvc.perform(request("tree",NODE + "_other")).andExpect(status().isForbidden());
        mvc.perform(request("self","us.company").param("caller","7036")).andExpect(status().isForbidden());
        var own = mvc.perform(request("self",NODE)).andExpect(status().isOk()).andReturn();
        assertEquals(List.of("case-a","case-b","case-c","case-d","case-k"),ids(own));
        assertFalse(manifest(own).get("include_descendants").asBoolean());
        var tree = mvc.perform(request("tree",NODE)).andExpect(status().isOk()).andReturn();
        assertEquals(6,ids(tree).size());
        assertEquals(List.of("case-i"),ids(mvc.perform(request("global","us.company")).andExpect(status().isOk()).andReturn()));
        jdbc.update("UPDATE authz.user_role_assignment SET active=false, revoked_at=clock_timestamp() WHERE user_account_id=7005");
        mvc.perform(request("tree",NODE)).andExpect(status().isForbidden());
    }

    @Test void filtersAndInvalidParametersUseTheListContract() throws Exception {
        var selected = mvc.perform(request("tree",NODE).param("status","NEW").param("severity","P1")
                .param("assignee","alice").param("component","action-fixture").param("sort","CASE_ID"))
                .andExpect(status().isOk()).andReturn();
        assertEquals(List.of("case-a","case-g"),ids(selected));
        mvc.perform(get("/action-list/export.csv").header("Authorization","Bearer tree")).andExpect(status().isUnprocessableEntity());
        for (var pair : List.of(Map.entry("scope_path","vn."),Map.entry("scope_path","VN"),Map.entry("sort","id;drop"),
                Map.entry("status","INVALID"),Map.entry("status",""),Map.entry("status","NEW,"),Map.entry("status","NEW,,RESOLVED"),
                Map.entry("severity","P0"),Map.entry("assignee"," "))) {
            var r = get("/action-list/export.csv").header("Authorization","Bearer tree").param("scope_path",NODE);
            if (pair.getKey().equals("scope_path")) r = request("tree",pair.getValue());
            else r.param(pair.getKey(),pair.getValue());
            mvc.perform(r).andExpect(status().isUnprocessableEntity());
        }
        var empty = mvc.perform(request("tree",NODE).param("component","x' OR true --")).andExpect(status().isOk()).andReturn();
        assertEquals(0,manifest(empty).get("row_count").asInt()); assertEquals(1,empty.getResponse().getContentAsString().lines().count());
    }

    @Test void allThreeOrdersExportBeyondFirstPageAndPublishSafeHeaders() throws Exception {
        largeFixture(450);
        for (var sort : ActionListSort.values()) {
            var r = mvc.perform(request("self",NODE).param("component","large-fixture").param("sort",sort.name()).param("page_size","1"))
                    .andExpect(status().isOk()).andExpect(content().contentType("text/csv;charset=UTF-8"))
                    .andExpect(header().string("Cache-Control","no-store"))
                    .andExpect(header().string("Content-Disposition","attachment; filename=\"action-list.csv\""))
                    .andExpect(header().string("X-Content-Type-Options","nosniff")).andReturn();
            var list = ids(r); assertEquals(450,list.size()); assertEquals(450,new HashSet<>(list).size());
            var expected = queries.page(new ActionListQuery(access.filterFor(7002,ScopePath.parse(NODE)),null,null,null,"large-fixture",sort),null,200);
            assertEquals(expected.stream().map(ErrorCase::getId).toList(),list.subList(0,200));
            var meta = manifest(r); assertEquals(450,meta.get("row_count").asInt()); assertEquals(NODE,meta.get("scope_path").asText());
            assertEquals(sort.name(),meta.path("filters").path("sort").asText());
            assertTrue(meta.get("data_as_of").isNull()); assertEquals(0,meta.get("dataset_version").asLong());
            assertNotNull(Instant.parse(meta.get("read_transaction_started_at").asText()));
        }
    }

    @Test void closedCasesAndMultilineFormulaFieldsRoundTripAsCsv() throws Exception {
        jdbc.update("UPDATE ops.error_case SET resolution_note=E'=1+1,\"x\"\\nchốt', assignee_user_id=E'alice\\r\\ninjected: yes' WHERE id='case-e'");
        var r = mvc.perform(request("tree",NODE).param("status","RESOLVED","WONT_FIX").param("sort","CASE_ID"))
                .andExpect(status().isOk()).andReturn();
        assertEquals(2,manifest(r).get("row_count").asInt());
        var dir = Path.of("build/w5-artifacts/csv-export"); Files.createDirectories(dir);
        Files.write(dir.resolve("closed.csv"),r.getResponse().getContentAsByteArray());
        Files.writeString(dir.resolve("manifest.json"),manifest(r).toString());
        var filtered = mvc.perform(request("tree",NODE).param("assignee","alice\r\ninjected: yes").param("status","RESOLVED"))
                .andExpect(status().isOk()).andReturn();
        assertFalse(filtered.getResponse().getHeader("X-Export-Manifest").contains("\r"));
        assertEquals("alice\r\ninjected: yes",manifest(filtered).path("filters").path("assignee").asText());
    }

    @Test void rowCapHasLookaheadAndByteCapFailsBeforeAnyCsvResponse() throws Exception {
        largeFixture(400);
        var capped = new ActionListExportLimits(400,8_388_608,Duration.ofSeconds(30),Duration.ofSeconds(5));
        var api = api(capped,queries);
        var exact = api.perform(request("self",NODE).param("component","large-fixture")).andExpect(status().isOk()).andReturn();
        assertEquals(400,manifest(exact).get("row_count").asInt());
        jdbc.update("INSERT INTO ops.error_case(id,fingerprint,source,component,error_category,error_code,title,severity,tenant_path) VALUES ('large-0401','extra','TEST','large-fixture','INFRA','CASE','extra','P1',?::ltree)",NODE);
        api.perform(request("self",NODE).param("component","large-fixture"))
                .andExpect(status().isUnprocessableEntity()).andExpect(content().contentTypeCompatibleWith("application/json"))
                .andExpect(header().doesNotExist("Content-Disposition"));
        var tiny = new ActionListExportLimits(10_000,1024,Duration.ofSeconds(30),Duration.ofSeconds(5));
        api(tiny,queries).perform(request("self",NODE).param("component","large-fixture"))
                .andExpect(status().isUnprocessableEntity()).andExpect(header().doesNotExist("X-Export-Manifest"));
    }

    @Test void readOnlyRepeatableSnapshotSurvivesConcurrentCaseAndGrantChanges() throws Exception {
        largeFixture(450);
        var first = new CountDownLatch(1); var changed = new CountDownLatch(1);
        ActionListQueryPort paused = (query,after,limit) -> {
            assertEquals("on",jdbc.queryForObject("SHOW transaction_read_only",String.class));
            assertEquals("repeatable read",jdbc.queryForObject("SHOW transaction_isolation",String.class));
            var rows = queries.page(query,after,limit);
            if (after == null) {
                first.countDown();
                try { if (!changed.await(10,TimeUnit.SECONDS)) throw new AssertionError("writer did not commit"); }
                catch (InterruptedException ex) { Thread.currentThread().interrupt(); throw new AssertionError(ex); }
            }
            return rows;
        };
        var workers = Executors.newSingleThreadExecutor();
        try {
            var result = workers.submit(() -> api(DEFAULT,paused).perform(request("self",NODE).param("component","large-fixture").param("sort","CASE_ID"))
                    .andExpect(status().isOk()).andReturn());
            assertTrue(first.await(10,TimeUnit.SECONDS));
            jdbc.update("UPDATE ops.error_case SET status='RESOLVED', last_seen_at=clock_timestamp() WHERE id='large-0300'");
            jdbc.update("DELETE FROM ops.error_case WHERE id='large-0350'");
            jdbc.update("UPDATE authz.user_role_assignment SET active=false, revoked_at=clock_timestamp() WHERE user_account_id=7002");
            changed.countDown();
            var r = result.get(15,TimeUnit.SECONDS); assertEquals(450,ids(r).size());
            assertTrue(ids(r).containsAll(List.of("large-0300","large-0350")));
            mvc.perform(request("self",NODE)).andExpect(status().isForbidden());
        } finally { changed.countDown(); workers.shutdownNow(); }
    }

    @Test void databaseLockReturns503WithoutLeakingSqlOrPartialCsv() throws Exception {
        var shortQuery = new ActionListExportLimits(10_000,8_388_608,Duration.ofSeconds(5),Duration.ofMillis(100));
        try (var lock = jdbc.getDataSource().getConnection()) {
            lock.setAutoCommit(false);
            try (var statement = lock.createStatement()) {
                statement.execute("LOCK ops.error_case IN ACCESS EXCLUSIVE MODE");
                api(shortQuery,queries).perform(request("self",NODE)).andExpect(status().isServiceUnavailable())
                        .andExpect(jsonPath("message").value("report query timed out, retry later"))
                        .andExpect(header().doesNotExist("Content-Disposition"));
            } finally { lock.rollback(); }
        }
    }

    @Test void totalBudgetAlsoStopsAnExportBetweenFastDatabasePages() throws Exception {
        largeFixture(450);
        var shortTotal = new ActionListExportLimits(10_000,8_388_608,Duration.ofSeconds(1),Duration.ofSeconds(1));
        ActionListQueryPort slow = (query,after,limit) -> {
            var rows = queries.page(query,after,limit);
            if (after == null) {
                try { Thread.sleep(1100); }
                catch (InterruptedException ex) { Thread.currentThread().interrupt(); throw new AssertionError(ex); }
            }
            return rows;
        };
        api(shortTotal,slow).perform(request("self",NODE).param("component","large-fixture"))
                .andExpect(status().isServiceUnavailable()).andExpect(header().doesNotExist("Content-Disposition"));
    }

    @Test void unavailableDatabaseReturns503AndNoCsv() throws Exception {
        int port;
        try (var socket = new ServerSocket(0)) { port = socket.getLocalPort(); }
        var offline = new JdbcTemplate(new DriverManagerDataSource(
                "jdbc:postgresql://127.0.0.1:" + port + "/missing?connectTimeout=1&socketTimeout=1","test","test"));
        var noAccess = new ReportAccessService(new PostgresScopeGrantReader(offline),Clock.systemUTC());
        var service = new ActionListExportService(new PostgresActionListExportAdapter(offline,noAccess,
                new PostgresActionListQueryAdapter(offline,5),DEFAULT));
        var api = MockMvcBuilders.standaloneSetup(new ActionListCsvController(service,DEFAULT,JSON))
                .setControllerAdvice(new AccessExceptionHandler(),new GlobalExceptionHandler())
                .addFilters(new ReportCallerFilter("self:7002",JSON)).build();
        api.perform(request("self",NODE)).andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("message").value("CSV export database unavailable"))
                .andExpect(header().doesNotExist("Content-Disposition"));
    }

    private static void largeFixture(int count) {
        jdbc.update("""
                INSERT INTO ops.error_case(id,fingerprint,source,component,error_category,error_code,title,severity,
                    tenant_path,first_seen_at,last_seen_at,due_at)
                SELECT 'large-' || lpad(g::text,4,'0'),md5(g::text),'TEST','large-fixture','INFRA','CASE','fixture','P1',?::ltree,
                    '2026-10-13T00:00:00Z'::timestamptz,'2026-10-13T00:00:00Z'::timestamptz,
                    CASE WHEN g%3=0 THEN NULL ELSE '2026-10-13T01:00:00Z'::timestamptz END
                FROM generate_series(1,?) g
                """,NODE,count);
    }
}

package com.company.report.integration;

import com.company.report.access.adapter.in.AccessExceptionHandler;
import com.company.report.access.adapter.in.ReportCallerFilter;
import com.company.report.access.adapter.out.PostgresScopeGrantReader;
import com.company.report.access.application.usecase.ReportAccessService;
import com.company.report.identityreport.adapter.in.UserListController;
import com.company.report.identityreport.adapter.out.PostgresUserDailySnapshotWriterAdapter;
import com.company.report.identityreport.adapter.out.PostgresUserListQueryAdapter;
import com.company.report.identityreport.application.usecase.BuildUserDailySnapshotService;
import com.company.report.identityreport.application.usecase.UserListService;
import com.company.report.shared.adapter.in.GlobalExceptionHandler;
import com.company.report.shared.adapter.out.PostgresJobRunRecorder;
import com.company.report.shared.adapter.out.PostgresReportMetaReader;
import com.company.report.shared.application.ReportMetaService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** GET /reports/users on the user snapshot of 01/09 built from the seeded identity data, checked against SQL. */
@Testcontainers
class UserListIntegrationTest {

    private static final LocalDate DAY = LocalDate.of(2026, 9, 1);
    private static final String TOKENS = "global:7036,branch:7005,regionself:7009";
    private static final ObjectMapper JSON = new ObjectMapper().registerModule(new JavaTimeModule())
            .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:15-alpine")
            .withDatabaseName("b2b_portal").withUsername("b2b_portal").withPassword("postgres")
            .withNetworkMode(System.getenv().getOrDefault("W4_TEST_NETWORK", "bridge"));

    private static JdbcTemplate jdbc;
    private static MockMvc mvc;

    @BeforeAll
    static void build() {
        jdbc = MockFleetEvents.migrate(POSTGRES);
        new BuildUserDailySnapshotService(new PostgresUserDailySnapshotWriterAdapter(jdbc), new PostgresJobRunRecorder(jdbc))
                .build(DAY);
        mvc = MockMvcBuilders.standaloneSetup(new UserListController(
                        new UserListService(new PostgresUserListQueryAdapter(jdbc, 5)),
                        new ReportAccessService(new PostgresScopeGrantReader(jdbc), Clock.systemUTC()),
                        new ReportMetaService(new PostgresReportMetaReader(jdbc), Clock.systemUTC())))
                .setControllerAdvice(new AccessExceptionHandler(), new GlobalExceptionHandler())
                .setMessageConverters(new MappingJackson2HttpMessageConverter(JSON))
                .addFilters(new ReportCallerFilter(TOKENS, JSON))
                .build();
    }

    @Test
    @DisplayName("GLOBAL vn over pages of 15: every user with a tenant once; no name or email in the response")
    void globalPages() throws Exception {
        List<JsonNode> rows = walk("global", "vn", "");

        assertEquals(count("tenant_path IS NOT NULL"), rows.size());
        assertEquals(rows.size(), rows.stream().map(r -> r.get("user_account_id").asLong()).distinct().count());
        assertTrue(rows.stream().noneMatch(r -> r.has("display_name") || r.has("email")));
    }

    @Test
    @DisplayName("SELF_ONLY region (7009): users of the region node only; SELF_AND_CHILDREN branch (7005): its branch")
    void scopeModes() throws Exception {
        assertEquals(count("tenant_path = 'vn.xanh_ha_noi'"), walk("regionself", "vn.xanh_ha_noi", "").size());
        assertEquals(count("tenant_path <@ 'vn.xanh_ha_noi.cau_giay'"), walk("branch", "vn.xanh_ha_noi.cau_giay", "").size());
        mvc.perform(get("/reports/users?date=" + DAY + "&scope_path=vn.xanh_ha_noi").header("Authorization", "Bearer branch"))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("never_logged_in and role filters match SQL; a lowercase role is a 422")
    void filters() throws Exception {
        assertEquals(count("tenant_path IS NOT NULL AND first_login_at IS NULL"),
                walk("global", "vn", "&never_logged_in=true").size());
        List<JsonNode> viewers = walk("global", "vn", "&role=REPORT_VIEWER");
        assertEquals(count("tenant_path IS NOT NULL AND 'REPORT_VIEWER' = ANY(role_codes)"), viewers.size());
        assertFalse(viewers.isEmpty());
        mvc.perform(get("/reports/users?date=" + DAY + "&scope_path=vn&role=report_viewer")
                .header("Authorization", "Bearer global")).andExpect(status().isUnprocessableEntity());
    }

    private static List<JsonNode> walk(String token, String scope, String extra) throws Exception {
        List<JsonNode> rows = new ArrayList<>();
        String cursor = "";
        while (true) {
            String body = mvc.perform(get("/reports/users?date=" + DAY + "&scope_path=" + scope + "&limit=15" + extra + cursor)
                            .header("Authorization", "Bearer " + token))
                    .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
            JsonNode page = JSON.readTree(body);
            page.get("data").forEach(rows::add);
            JsonNode next = page.get("meta").get("next_cursor");
            if (next == null || next.isNull()) {
                return rows;
            }
            cursor = "&cursor=" + next.asText();
        }
    }

    private static int count(String condition) {
        Integer n = jdbc.queryForObject("SELECT count(*) FROM rpt.user_daily_snapshot WHERE snapshot_date = ? AND "
                + condition, Integer.class, DAY);
        return n == null ? 0 : n;
    }
}

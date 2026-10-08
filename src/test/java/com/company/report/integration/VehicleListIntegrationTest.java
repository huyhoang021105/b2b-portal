package com.company.report.integration;

import com.company.report.access.adapter.in.AccessExceptionHandler;
import com.company.report.access.adapter.in.ReportCallerFilter;
import com.company.report.access.adapter.out.PostgresScopeGrantReader;
import com.company.report.access.application.usecase.ReportAccessService;
import com.company.report.fleet.adapter.in.VehicleListController;
import com.company.report.fleet.adapter.out.PostgresVehicleListQueryAdapter;
import com.company.report.fleet.adapter.out.PostgresVehicleSnapshotRepositoryAdapter;
import com.company.report.fleet.adapter.out.PostgresVehicleStateSourceAdapter;
import com.company.report.fleet.application.usecase.BuildVehicleDailySnapshotService;
import com.company.report.fleet.application.usecase.VehicleListService;
import com.company.report.shared.adapter.in.GlobalExceptionHandler;
import com.company.report.shared.adapter.out.PostgresJobRunHistoryAdapter;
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
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** GET /reports/vehicles on the golden snapshot of 01/09: paging, sort, filters and scope, against plain SQL. */
@Testcontainers
class VehicleListIntegrationTest {

    private static final LocalDate FIRST_DAY = LocalDate.of(2026, 8, 24);
    private static final LocalDate DAY = LocalDate.of(2026, 9, 1);
    private static final String TOKENS = "global:7036,region:7004,regionself:7009";
    private static final ObjectMapper JSON = new ObjectMapper().registerModule(new JavaTimeModule())
            .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:15-alpine")
            .withDatabaseName("b2b_portal").withUsername("b2b_portal").withPassword("postgres")
            .withNetworkMode(System.getenv().getOrDefault("W4_TEST_NETWORK", "bridge"));

    private static JdbcTemplate jdbc;
    private static MockMvc mvc;

    @BeforeAll
    static void build() throws Exception {
        jdbc = MockFleetEvents.migrate(POSTGRES);
        MockFleetEvents.loadEvents(jdbc);
        BuildVehicleDailySnapshotService vehicles = new BuildVehicleDailySnapshotService(
                new PostgresVehicleStateSourceAdapter(jdbc), new PostgresVehicleSnapshotRepositoryAdapter(jdbc),
                new PostgresJobRunRecorder(jdbc), new PostgresJobRunHistoryAdapter(jdbc));
        for (LocalDate day = FIRST_DAY; !day.isAfter(DAY); day = day.plusDays(1)) {
            vehicles.build(day);
        }
        mvc = MockMvcBuilders.standaloneSetup(new VehicleListController(
                        new VehicleListService(new PostgresVehicleListQueryAdapter(jdbc, 5)),
                        new ReportAccessService(new PostgresScopeGrantReader(jdbc), Clock.systemUTC()),
                        new ReportMetaService(new PostgresReportMetaReader(jdbc), Clock.systemUTC())))
                .setControllerAdvice(new AccessExceptionHandler(), new GlobalExceptionHandler())
                .setMessageConverters(new MappingJackson2HttpMessageConverter(JSON))
                .addFilters(new ReportCallerFilter(TOKENS, JSON))
                .build();
    }

    @Test
    @DisplayName("walking every page (limit 40) returns each vehicle of the day once, by vehicle_id")
    void pagesMatchSql() throws Exception {
        List<JsonNode> rows = walk("global", "vn", "", 40);

        assertEquals(count("SELECT count(*) FROM rpt.vehicle_daily_snapshot WHERE snapshot_date = ?"), rows.size());
        for (int i = 1; i < rows.size(); i++) {
            assertTrue(rows.get(i).get("vehicle_id").asLong() > rows.get(i - 1).get("vehicle_id").asLong());
        }
    }

    @Test
    @DisplayName("SELF_ONLY on the region (7009): only the 28 vehicles attached to the region itself, no branch vehicle")
    void selfOnlyRegion() throws Exception {
        List<JsonNode> rows = walk("regionself", "vn.xanh_ha_noi", "", 10);

        assertEquals(28, rows.size());
        assertTrue(rows.stream().allMatch(r -> r.get("owning_tenant_path").asText().equals("vn.xanh_ha_noi")));
    }

    @Test
    @DisplayName("-unassigned_days across pages of 7: never increasing, nothing lost; unassigned_over=7 matches SQL")
    void sortAndFilter() throws Exception {
        List<JsonNode> rows = walk("global", "vn", "&sort=-unassigned_days", 7);
        assertEquals(count("SELECT count(*) FROM rpt.vehicle_daily_snapshot WHERE snapshot_date = ?"), rows.size());
        for (int i = 1; i < rows.size(); i++) {
            assertTrue(rows.get(i).get("unassigned_days").asInt() <= rows.get(i - 1).get("unassigned_days").asInt());
        }

        List<JsonNode> over = walk("global", "vn", "&unassigned_over=7", 200);
        assertEquals(count("SELECT count(*) FROM rpt.vehicle_daily_snapshot WHERE snapshot_date = ? AND unassigned_days > 7"),
                over.size());
        assertTrue(over.size() > 0 && over.stream().allMatch(r -> r.get("unassigned_days").asInt() > 7));
    }

    @Test
    @DisplayName("a SELF_AND_CHILDREN caller's cursor replayed by a SELF_ONLY caller on the same scope: 422; bad sort/limit: 422")
    void cursorCannotChangeHands() throws Exception {
        String cursor = page("region", "vn.xanh_ha_noi", "", 5).get("meta").get("next_cursor").asText();

        mvc.perform(vehicles("regionself", "vn.xanh_ha_noi", "&cursor=" + cursor, 5)).andExpect(status().isUnprocessableEntity());
        mvc.perform(vehicles("region", "vn.xanh_ha_noi", "&cursor=" + cursor, 5)).andExpect(status().isOk());
        mvc.perform(vehicles("global", "vn", "&sort=vin", 5)).andExpect(status().isUnprocessableEntity());
        mvc.perform(vehicles("global", "vn", "", 500)).andExpect(status().isUnprocessableEntity());
    }

    private static List<JsonNode> walk(String token, String scope, String extra, int limit) throws Exception {
        List<JsonNode> rows = new ArrayList<>();
        String cursorParam = "";
        while (true) {
            JsonNode page = page(token, scope, extra + cursorParam, limit);
            page.get("data").forEach(rows::add);
            JsonNode next = page.get("meta").get("next_cursor");
            if (next == null || next.isNull()) {
                return rows;
            }
            cursorParam = "&cursor=" + next.asText();
        }
    }

    private static JsonNode page(String token, String scope, String extra, int limit) throws Exception {
        String body = mvc.perform(vehicles(token, scope, extra, limit)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return JSON.readTree(body);
    }

    private static MockHttpServletRequestBuilder vehicles(String token, String scope, String extra, int limit) {
        return get("/reports/vehicles?date=" + DAY + "&scope_path=" + scope + "&limit=" + limit + extra)
                .header("Authorization", "Bearer " + token);
    }

    private static int count(String sql) {
        Integer n = jdbc.queryForObject(sql, Integer.class, DAY);
        return n == null ? 0 : n;
    }
}

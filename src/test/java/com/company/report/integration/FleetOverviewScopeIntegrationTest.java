package com.company.report.integration;

import com.company.report.access.adapter.in.AccessExceptionHandler;
import com.company.report.access.adapter.in.ReportCallerFilter;
import com.company.report.access.adapter.out.PostgresScopeGrantReader;
import com.company.report.access.application.usecase.ReportAccessService;
import com.company.report.fleet.adapter.in.FleetOverviewController;
import com.company.report.fleet.adapter.in.FleetTrendController;
import com.company.report.fleet.adapter.out.PostgresFleetDailyRollupQueryAdapter;
import com.company.report.fleet.adapter.out.PostgresFleetDailyRollupWriterAdapter;
import com.company.report.fleet.adapter.out.PostgresVehicleSnapshotRepositoryAdapter;
import com.company.report.fleet.adapter.out.PostgresVehicleStateSourceAdapter;
import com.company.report.fleet.application.usecase.BuildFleetDailyRollupService;
import com.company.report.fleet.application.usecase.BuildVehicleDailySnapshotService;
import com.company.report.fleet.application.usecase.FleetOverviewService;
import com.company.report.shared.adapter.in.GlobalExceptionHandler;
import com.company.report.shared.adapter.out.PostgresJobRunHistoryAdapter;
import com.company.report.shared.adapter.out.PostgresJobRunRecorder;
import com.company.report.shared.adapter.out.PostgresReportMetaReader;
import com.company.report.shared.application.ReportMetaService;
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

import java.sql.Connection;
import java.sql.Statement;
import java.time.Clock;
import java.time.LocalDate;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * GET /reports/fleet-overview end to end on PostgreSQL: seeded grants (V15) decide which rollup rows come back,
 * for each scope_mode, and a query blocked past its timeout answers 503. The golden first day is built once.
 */
@Testcontainers
class FleetOverviewScopeIntegrationTest {

    private static final LocalDate DAY = LocalDate.of(2026, 8, 24);
    private static final String TOKENS = "sac:7005,self:7002,both:7004,global:7036";

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:15-alpine")
            .withDatabaseName("b2b_portal").withUsername("b2b_portal").withPassword("postgres")
            .withNetworkMode(System.getenv().getOrDefault("W4_TEST_NETWORK", "bridge"));

    private static JdbcTemplate jdbc;
    private static MockMvc mvc;

    @BeforeAll
    static void buildFirstDay() throws Exception {
        jdbc = MockFleetEvents.migrate(POSTGRES);
        PostgresJobRunRecorder recorder = new PostgresJobRunRecorder(jdbc);
        PostgresJobRunHistoryAdapter history = new PostgresJobRunHistoryAdapter(jdbc);
        MockFleetEvents.loadEvents(jdbc);
        new BuildVehicleDailySnapshotService(new PostgresVehicleStateSourceAdapter(jdbc),
                new PostgresVehicleSnapshotRepositoryAdapter(jdbc), recorder, history).build(DAY);
        new BuildFleetDailyRollupService(new PostgresFleetDailyRollupWriterAdapter(jdbc), recorder, history).build(DAY);

        ObjectMapper json = new ObjectMapper().registerModule(new JavaTimeModule())
                .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
        FleetOverviewService fleet = new FleetOverviewService(new PostgresFleetDailyRollupQueryAdapter(jdbc, 1));
        ReportAccessService access = new ReportAccessService(new PostgresScopeGrantReader(jdbc), Clock.systemUTC());
        ReportMetaService meta = new ReportMetaService(new PostgresReportMetaReader(jdbc), Clock.systemUTC());
        mvc = MockMvcBuilders.standaloneSetup(new FleetOverviewController(fleet, access, meta),
                        new FleetTrendController(fleet, access, meta))
                .setControllerAdvice(new AccessExceptionHandler(), new GlobalExceptionHandler())
                .setMessageConverters(new MappingJackson2HttpMessageConverter(json))
                .addFilters(new ReportCallerFilter(TOKENS, json))
                .build();
    }

    @Test
    @DisplayName("SELF_AND_CHILDREN 7005 on cau_giay: its row only; SELF_ONLY 7002 on quan_1: its row only")
    void branchCallers() throws Exception {
        mvc.perform(fleet("sac", "vn.xanh_ha_noi.cau_giay"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[*].scope_path", contains("vn.xanh_ha_noi.cau_giay")))
                .andExpect(jsonPath("$.meta.revision").value(1));
        mvc.perform(fleet("self", "vn.gsm_sai_gon.quan_1"))
                .andExpect(jsonPath("$.data[*].scope_path", contains("vn.gsm_sai_gon.quan_1")));
    }

    @Test
    @DisplayName("7004 has SELF_ONLY and SELF_AND_CHILDREN on xanh_ha_noi: region and both branches")
    void widestGrant() throws Exception {
        mvc.perform(fleet("both", "vn.xanh_ha_noi"))
                .andExpect(jsonPath("$.data[*].scope_path",
                        contains("vn.xanh_ha_noi", "vn.xanh_ha_noi.cau_giay", "vn.xanh_ha_noi.long_bien")));
    }

    @Test
    @DisplayName("GLOBAL 7036: all 7 nodes for vn; branch callers asking wider get 403, no rows leak")
    void globalAndDenied() throws Exception {
        mvc.perform(fleet("global", "vn")).andExpect(jsonPath("$.data", hasSize(7)));
        mvc.perform(fleet("sac", "vn.xanh_ha_noi")).andExpect(status().isForbidden());
        mvc.perform(fleet("self", "vn.gsm_sai_gon")).andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("fleet-trend on the DB: only the requested scope's row per built day, never its children")
    void trendIsExactScope() throws Exception {
        mvc.perform(get("/reports/fleet-trend").header("Authorization", "Bearer both")
                        .param("from", "2026-08-20").param("to", DAY.toString()).param("scope_path", "vn.xanh_ha_noi"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[*].scope_path", contains("vn.xanh_ha_noi")))
                .andExpect(jsonPath("$.data[0].snapshot_date").value(DAY.toString()));
    }

    @Test
    @DisplayName("a query blocked longer than its 1 s timeout answers 503, not 500 and not a hang")
    void timeoutIs503() throws Exception {
        try (Connection locker = jdbc.getDataSource().getConnection(); Statement s = locker.createStatement()) {
            locker.setAutoCommit(false);
            s.execute("LOCK TABLE rpt.fleet_daily_rollup IN ACCESS EXCLUSIVE MODE");
            mvc.perform(fleet("global", "vn"))
                    .andExpect(status().isServiceUnavailable())
                    .andExpect(jsonPath("$.message").value("report query timed out, retry later"));
            locker.rollback();
        }
    }

    private static MockHttpServletRequestBuilder fleet(String token, String scope) {
        return get("/reports/fleet-overview").header("Authorization", "Bearer " + token)
                .param("date", DAY.toString()).param("scope_path", scope);
    }
}

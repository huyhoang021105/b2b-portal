package com.company.report.integration;

import com.company.report.access.adapter.in.AccessExceptionHandler;
import com.company.report.access.adapter.in.ReportCallerFilter;
import com.company.report.access.adapter.out.PostgresScopeGrantReader;
import com.company.report.access.application.usecase.ReportAccessService;
import com.company.report.fleet.adapter.out.PostgresVehicleSnapshotRepositoryAdapter;
import com.company.report.fleet.adapter.out.PostgresVehicleStateSourceAdapter;
import com.company.report.fleet.application.usecase.BuildVehicleDailySnapshotService;
import com.company.report.identityreport.adapter.in.OrgOverviewController;
import com.company.report.identityreport.adapter.out.PostgresOrgDailySnapshotWriterAdapter;
import com.company.report.identityreport.adapter.out.PostgresOrgOverviewQueryAdapter;
import com.company.report.identityreport.application.usecase.BuildOrgDailySnapshotService;
import com.company.report.identityreport.application.usecase.OrgOverviewService;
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

import java.time.Clock;
import java.time.LocalDate;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * GET /reports/org-overview on the golden data of 05/09 (the first day org 13 "Mai Linh", with no root tenant,
 * exists). An organization row totals all its branches, so it is visible only through a scope that contains
 * its root: a branch-level caller sees none.
 */
@Testcontainers
class OrgOverviewIntegrationTest {

    private static final LocalDate FIRST_DAY = LocalDate.of(2026, 8, 24);
    private static final LocalDate DAY = LocalDate.of(2026, 9, 5);
    private static final String TOKENS = "sac:7005,self:7002,region:7004,global:7036";

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:15-alpine")
            .withDatabaseName("b2b_portal").withUsername("b2b_portal").withPassword("postgres")
            .withNetworkMode(System.getenv().getOrDefault("W4_TEST_NETWORK", "bridge"));

    private static MockMvc mvc;

    @BeforeAll
    static void build() throws Exception {
        JdbcTemplate jdbc = MockFleetEvents.migrate(POSTGRES);
        PostgresJobRunRecorder recorder = new PostgresJobRunRecorder(jdbc);
        PostgresJobRunHistoryAdapter history = new PostgresJobRunHistoryAdapter(jdbc);
        MockFleetEvents.loadEvents(jdbc);
        BuildVehicleDailySnapshotService vehicles = new BuildVehicleDailySnapshotService(
                new PostgresVehicleStateSourceAdapter(jdbc), new PostgresVehicleSnapshotRepositoryAdapter(jdbc), recorder, history);
        for (LocalDate day = FIRST_DAY; !day.isAfter(DAY); day = day.plusDays(1)) {
            vehicles.build(day);
        }
        new BuildOrgDailySnapshotService(new PostgresOrgDailySnapshotWriterAdapter(jdbc), recorder, history).build(DAY);

        ObjectMapper json = new ObjectMapper().registerModule(new JavaTimeModule())
                .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
        mvc = MockMvcBuilders.standaloneSetup(new OrgOverviewController(
                        new OrgOverviewService(new PostgresOrgOverviewQueryAdapter(jdbc, 5)),
                        new ReportAccessService(new PostgresScopeGrantReader(jdbc), Clock.systemUTC()),
                        new ReportMetaService(new PostgresReportMetaReader(jdbc), Clock.systemUTC())))
                .setControllerAdvice(new AccessExceptionHandler(), new GlobalExceptionHandler())
                .setMessageConverters(new MappingJackson2HttpMessageConverter(json))
                .addFilters(new ReportCallerFilter(TOKENS, json))
                .build();
    }

    @Test
    @DisplayName("GLOBAL at vn: every organization, including the one with no root tenant yet")
    void countrySeesAll() throws Exception {
        mvc.perform(org("global", "vn"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[*].organization_id", containsInAnyOrder(11, 12, 13)))
                .andExpect(jsonPath("$.meta.revision").value(1));
    }

    @Test
    @DisplayName("region caller (7004 on xanh_ha_noi): its own organization only, not org 13 without a root")
    void regionSeesOwnOrganization() throws Exception {
        mvc.perform(org("region", "vn.xanh_ha_noi"))
                .andExpect(jsonPath("$.data[*].organization_id", contains(11)));
    }

    @Test
    @DisplayName("branch callers (SELF_AND_CHILDREN cau_giay, SELF_ONLY quan_1): no organization row leaks")
    void branchSeesNoOrganization() throws Exception {
        mvc.perform(org("sac", "vn.xanh_ha_noi.cau_giay")).andExpect(status().isOk()).andExpect(jsonPath("$.data").isEmpty());
        mvc.perform(org("self", "vn.gsm_sai_gon.quan_1")).andExpect(status().isOk()).andExpect(jsonPath("$.data").isEmpty());
        mvc.perform(org("sac", "vn.xanh_ha_noi")).andExpect(status().isForbidden());
    }

    private static MockHttpServletRequestBuilder org(String token, String scope) {
        return get("/reports/org-overview").header("Authorization", "Bearer " + token)
                .param("date", DAY.toString()).param("scope_path", scope);
    }
}

package com.company.report.integration;

import com.company.report.access.adapter.in.*;
import com.company.report.access.adapter.out.PostgresScopeGrantReader;
import com.company.report.access.application.usecase.ReportAccessService;
import com.company.report.errorcase.adapter.in.ErrorCaseController;
import com.company.report.errorcase.adapter.out.PostgresErrorCaseRepositoryAdapter;
import com.company.report.errorcase.application.usecase.ErrorCaseService;
import com.company.report.shared.adapter.in.GlobalExceptionHandler;
import com.company.report.telemetry.adapter.in.TelemetryController;
import com.company.report.telemetry.adapter.out.PostgresTelemetryRollupRepositoryAdapter;
import com.company.report.telemetry.application.usecase.TelemetryService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.*;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.*;
import java.time.*;
import java.util.List;
import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@Testcontainers
class LegacyReportScopeIntegrationTest {
    @Container static final PostgreSQLContainer<?> DB = new PostgreSQLContainer<>("postgres:15-alpine")
            .withUsername("b2b_portal").withPassword("test")
            .withNetworkMode(System.getenv().getOrDefault("W4_TEST_NETWORK", "bridge"));
    private static final String NODE = "vn.xanh_ha_noi";
    private static final LocalDate DAY = LocalDate.of(2026, 9, 22);
    private static MockMvc mvc;

    @BeforeAll static void setup() {
        var jdbc = MockFleetEvents.migrate(DB);
        jdbc.update("UPDATE authz.user_role_assignment SET scope_node = ?::ltree, scope_mode = 'SELF_ONLY' WHERE user_account_id = 7002", NODE);
        jdbc.update("UPDATE authz.user_role_assignment SET scope_node = ?::ltree, scope_mode = 'SELF_AND_CHILDREN' WHERE user_account_id = 7005", NODE);
        jdbc.update("UPDATE authz.user_role_assignment SET scope_node = ?::ltree, scope_mode = 'SELF_ONLY' WHERE user_account_id = 7009", NODE + "_other");
        for (String path : List.of(NODE, NODE + ".cau_giay", NODE + "_other", "us.company")) {
            jdbc.update("""
                    INSERT INTO ops.error_case(id, fingerprint, source, component, error_category, error_code, title,
                        severity, status, first_seen_at, last_seen_at, tenant_path)
                    VALUES (?, ?, 'VEHICLE_COMMAND', 'demo', 'INFRA', 'failed', 'fixture', 'P1', 'NEW', now(), now(), ?::ltree)
                    """, path, path, path);
            jdbc.update("INSERT INTO rpt.telemetry_daily_rollup(snapshot_date, scope_path, vehicles_total) VALUES (?, ?::ltree, 99)", DAY, path);
        }
        jdbc.update("""
                INSERT INTO ops.error_case(id, fingerprint, source, component, error_category, error_code, title, severity)
                VALUES ('unscoped', 'unscoped', 'VEHICLE_COMMAND', 'demo', 'INFRA', 'failed', 'fixture', 'P1')
                """);
        jdbc.update("""
                INSERT INTO rpt.vehicle_daily_snapshot(snapshot_date, vehicle_id, country_code, owning_tenant_path,
                    vin, status, has_active_driver, unassigned_days, is_new, status_changed, owning_tenant_id)
                SELECT ?::date, tenant_id, 'vn', tenant_path, 'fixture-' || tenant_id,
                    'OPERATIONAL', false, 0, false, false, tenant_id
                FROM rpt.dim_tenant WHERE tenant_path IN (?::ltree, (? || '.cau_giay')::ltree)
                """, DAY, NODE, NODE);
        jdbc.update("""
                INSERT INTO rpt.telemetry_daily_snapshot(snapshot_date, vehicle_id, owning_tenant_path, revision,
                    data_status, soh_pct_last, cell_temp_max_c)
                SELECT snapshot_date, vehicle_id, owning_tenant_path, 1, 'OK', 20, 60
                FROM rpt.vehicle_daily_snapshot WHERE snapshot_date = ?
                """, DAY);
        jdbc.update("""
                INSERT INTO rpt.telemetry_daily_snapshot(snapshot_date, vehicle_id, owning_tenant_path, revision,
                    data_status, soh_pct_last, cell_temp_max_c)
                SELECT snapshot_date, vehicle_id, owning_tenant_path, 2, 'OK', 90, 35
                FROM rpt.vehicle_daily_snapshot WHERE snapshot_date = ? AND owning_tenant_path = ?::ltree
                """, DAY, NODE);
        var json = new ObjectMapper().findAndRegisterModules();
        var access = new ReportAccessService(new PostgresScopeGrantReader(jdbc), Clock.systemUTC());
        mvc = MockMvcBuilders.standaloneSetup(
                new ErrorCaseController(new ErrorCaseService(new PostgresErrorCaseRepositoryAdapter(jdbc)), access),
                new TelemetryController(new TelemetryService(new PostgresTelemetryRollupRepositoryAdapter(jdbc)), access))
                .setControllerAdvice(new AccessExceptionHandler(), new GlobalExceptionHandler())
                .setMessageConverters(new MappingJackson2HttpMessageConverter(json))
                .addFilters(new ReportCallerFilter("self:7002,tree:7005,global:7036,empty:7009,none:999999", json)).build();
    }

    @Test void caseScopesAndComponentAreAppliedInSql() throws Exception {
        mvc.perform(read("error-cases", "self", NODE)).andExpect(jsonPath("$[*].tenant_path", contains(NODE)));
        mvc.perform(read("error-cases", "tree", NODE)).andExpect(jsonPath("$.length()").value(2));
        mvc.perform(read("error-cases", "tree", NODE).param("component", "other")).andExpect(jsonPath("$.length()").value(0));
        mvc.perform(read("error-cases", "tree", NODE + ".cau_giay")).andExpect(jsonPath("$.length()").value(1));
    }

    @Test void selfOnlyTelemetryExcludesChildMetricsAndUsesLatestRevision() throws Exception {
        mvc.perform(read("telemetry-overview", "self", NODE)).andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].vehicles_total").value(1)).andExpect(jsonPath("$[0].vehicles_reporting").value(1))
                .andExpect(jsonPath("$[0].avg_soh_pct").value(90)).andExpect(jsonPath("$[0].reporting_rate_pct").value(100));
        mvc.perform(read("telemetry-overview", "tree", NODE)).andExpect(jsonPath("$.length()").value(2));
        mvc.perform(get("/reports/telemetry-overview").header("Authorization", "Bearer self")
                        .param("scope_path", NODE).param("date", "2026-09-21"))
                .andExpect(jsonPath("$.length()").value(0));
        mvc.perform(read("telemetry-overview", "empty", NODE + "_other"))
                .andExpect(jsonPath("$[0].vehicles_total").value(0))
                .andExpect(jsonPath("$[0].reporting_rate_pct").value(org.hamcrest.Matchers.nullValue()))
                .andExpect(jsonPath("$[0].avg_soh_pct").value(org.hamcrest.Matchers.nullValue()));
    }

    @Test void bothRoutesFailClosedAndGlobalCanSelectAnotherRoot() throws Exception {
        for (String route : List.of("error-cases", "telemetry-overview")) {
            mvc.perform(read(route, "bad", NODE)).andExpect(status().isUnauthorized());
            mvc.perform(get("/reports/" + route)).andExpect(status().isUnauthorized());
            mvc.perform(read(route, "none", NODE)).andExpect(status().isForbidden());
            mvc.perform(read(route, "tree", NODE + "_other")).andExpect(status().isForbidden());
            mvc.perform(read(route, "self", NODE + ".cau_giay")).andExpect(status().isForbidden());
            mvc.perform(read(route, "tree", "us.company")).andExpect(status().isForbidden());
            mvc.perform(read(route, "global", "us.company")).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1));
            mvc.perform(read(route, "global", "vn")).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(3));
            mvc.perform(get("/reports/" + route).header("Authorization", "Bearer global")).andExpect(status().isBadRequest());
            mvc.perform(read(route, "global", "vn';DROP TABLE x;--")).andExpect(status().isUnprocessableEntity());
        }
    }

    private static MockHttpServletRequestBuilder read(String route, String token, String scope) {
        return get("/reports/" + route).header("Authorization", "Bearer " + token)
                .param("scope_path", scope).param("date", DAY.toString());
    }
}

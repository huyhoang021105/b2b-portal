package com.company.report.unit;

import com.company.report.access.adapter.in.AccessExceptionHandler;
import com.company.report.access.adapter.in.ReportCallerFilter;
import com.company.report.access.application.usecase.ReportAccessService;
import com.company.report.access.domain.ScopeFilter;
import com.company.report.access.domain.ScopeGrant;
import com.company.report.access.domain.ScopeMode;
import com.company.report.fleet.adapter.in.FleetOverviewController;
import com.company.report.fleet.application.port.FleetOverviewUseCase;
import com.company.report.fleet.domain.FleetDailyRollup;
import com.company.report.shared.ScopePath;
import com.company.report.shared.adapter.in.GlobalExceptionHandler;
import com.company.report.shared.adapter.in.web.TraceIdFilter;
import com.company.report.shared.application.ReportMetaService;
import com.company.report.shared.application.port.ReportMetaReader;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class FleetOverviewControllerTest {

    private static final LocalDate DAY = LocalDate.of(2026, 9, 8);
    private static final ScopePath XANH = ScopePath.parse("vn.xanh_ha_noi");
    private static final Instant BUILT = Instant.parse("2026-09-09T02:05:00Z");
    /** user 1: SELF_AND_CHILDREN on xanh_ha_noi, user 2: SELF_ONLY on xanh_ha_noi, user 3: GLOBAL. */
    private static final Map<Long, List<ScopeGrant>> GRANTS = Map.of(
            1L, List.of(new ScopeGrant(XANH, ScopeMode.SELF_AND_CHILDREN)),
            2L, List.of(new ScopeGrant(XANH, ScopeMode.SELF_ONLY)),
            3L, List.of(new ScopeGrant(ScopePath.parse("vn"), ScopeMode.GLOBAL)));

    private MockMvc mockMvc;
    private FleetOverviewUseCase useCase;

    @BeforeEach
    void setUp() {
        useCase = mock(FleetOverviewUseCase.class);
        ReportAccessService access = new ReportAccessService((user, at) -> GRANTS.getOrDefault(user, List.of()),
                Clock.systemUTC());
        ReportMetaReader builds = (job, day) -> day.equals(DAY) ? Optional.of(new ReportMetaReader.Build(BUILT, 2))
                : Optional.empty();
        ReportMetaService meta = new ReportMetaService(builds, Clock.fixed(Instant.parse("2026-10-08T00:00:00Z"), ZoneOffset.UTC));
        mockMvc = MockMvcBuilders.standaloneSetup(new FleetOverviewController(useCase, access, meta))
                .setControllerAdvice(new AccessExceptionHandler(), new GlobalExceptionHandler())
                .addFilters(new TraceIdFilter(), new ReportCallerFilter("t1:1,t2:2,t3:3",
                        new ObjectMapper().registerModule(new JavaTimeModule())))
                .build();
    }

    @Test
    @DisplayName("valid date + scope_path returns 200: rows in data with contract column names, meta of the day's build")
    void returnsRollupRows() throws Exception {
        when(useCase.overview(DAY, new ScopeFilter(XANH, true))).thenReturn(List.of(
                new FleetDailyRollup(DAY, XANH, 95, 80, 10, 5, 85, 10, 3, 1, 1, null, null, 120, 100, 30)));

        mockMvc.perform(fleet("t1", "2026-09-08", "vn.xanh_ha_noi"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].scope_path").value("vn.xanh_ha_noi"))
                .andExpect(jsonPath("$.data[0].total_vehicles").value(95))
                .andExpect(jsonPath("$.data[0].unassigned_over_7d").value(3))
                .andExpect(jsonPath("$.data[0].added_7d").value(nullValue()))
                .andExpect(jsonPath("$.data[0].total_drivers").value(120))
                .andExpect(jsonPath("$.data[0].drivers_unassigned").value(30))
                .andExpect(jsonPath("$.data[0].active_rate").value(0.8421))   // 80 / 95, 4 decimals
                .andExpect(jsonPath("$.meta.revision").value(2))
                .andExpect(jsonPath("$.meta.data_as_of").exists())
                .andExpect(jsonPath("$.meta.generated_at").exists());
    }

    @Test
    @DisplayName("a scope with 0 vehicles returns active_rate null, not 0 and not an error")
    void activeRateIsNullWithoutVehicles() throws Exception {
        ScopePath empty = ScopePath.parse("vn.empty");
        when(useCase.overview(DAY, new ScopeFilter(empty, true))).thenReturn(List.of(
                new FleetDailyRollup(DAY, empty, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0)));

        mockMvc.perform(fleet("t3", "2026-09-08", "vn.empty"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].total_vehicles").value(0))
                .andExpect(jsonPath("$.data[0].active_rate").value(nullValue()));
    }

    @Test
    @DisplayName("SELF_ONLY caller: the use case gets an exact-scope filter, so child rows cannot come back")
    void selfOnlyGetsExactFilter() throws Exception {
        mockMvc.perform(fleet("t2", "2026-09-08", "vn.xanh_ha_noi")).andExpect(status().isOk());

        verify(useCase).overview(DAY, new ScopeFilter(XANH, false));
    }

    @Test
    @DisplayName("no token: 401; a scope outside the caller's grants: 403; the use case is never called")
    void unauthenticatedOrOutOfScope() throws Exception {
        mockMvc.perform(get("/reports/fleet-overview").param("date", "2026-09-08").param("scope_path", "vn"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(fleet("t1", "2026-09-08", "vn"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("no access to scope vn"));
        mockMvc.perform(fleet("t1", "2026-09-08", "vn.gsm_sai_gon")).andExpect(status().isForbidden());
        verify(useCase, never()).overview(any(), any());
    }

    @Test
    @DisplayName("a day never built: empty data, data_as_of null, revision 0")
    void neverBuiltDay() throws Exception {
        mockMvc.perform(fleet("t1", "2030-01-01", "vn.xanh_ha_noi"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").isEmpty())
                .andExpect(jsonPath("$.meta.data_as_of").value(nullValue()))
                .andExpect(jsonPath("$.meta.revision").value(0));
    }

    @Test
    @DisplayName("missing date returns 422 envelope, use case not called")
    void missingDateIs422() throws Exception {
        mockMvc.perform(get("/reports/fleet-overview").header("Authorization", "Bearer t1").param("scope_path", "vn"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.errors[0]").value(containsString("date")));
        verify(useCase, never()).overview(any(), any());
    }

    @Test
    @DisplayName("scope_path with uppercase, hyphen or SQL is rejected with 422 before reaching the DB")
    void invalidScopeIs422() throws Exception {
        for (String bad : List.of("VN.Xanh", "vn.xanh-ha-noi", "vn'; DROP TABLE x;--", "vn..x")) {
            mockMvc.perform(fleet("t3", "2026-09-08", bad))
                    .andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.errors[0]").value(containsString("scope_path")));
        }
        verify(useCase, never()).overview(any(), any());
    }

    @Test
    @DisplayName("unparseable date returns 422, not 500")
    void badDateIs422() throws Exception {
        mockMvc.perform(fleet("t3", "08/09/2026", "vn")).andExpect(status().isUnprocessableEntity());
    }

    private static MockHttpServletRequestBuilder fleet(String token, String date, String scope) {
        return get("/reports/fleet-overview").header("Authorization", "Bearer " + token)
                .param("date", date).param("scope_path", scope);
    }
}

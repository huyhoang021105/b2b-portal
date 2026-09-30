package com.company.report.unit;

import com.company.report.fleet.adapter.in.FleetOverviewController;
import com.company.report.fleet.application.port.FleetOverviewUseCase;
import com.company.report.fleet.domain.FleetDailyRollup;
import com.company.report.shared.ScopePath;
import com.company.report.shared.adapter.in.GlobalExceptionHandler;
import com.company.report.shared.adapter.in.web.TraceIdFilter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.LocalDate;
import java.util.List;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class FleetOverviewControllerTest {

    private static final LocalDate DAY = LocalDate.of(2026, 9, 8);

    private MockMvc mockMvc;
    private FleetOverviewUseCase useCase;

    @BeforeEach
    void setUp() {
        useCase = mock(FleetOverviewUseCase.class);
        mockMvc = MockMvcBuilders.standaloneSetup(new FleetOverviewController(useCase))
                .setControllerAdvice(new GlobalExceptionHandler())
                .addFilters(new TraceIdFilter())
                .build();
    }

    @Test
    @DisplayName("valid date + scope_path returns 200 with contract column names")
    void returnsRollupRows() throws Exception {
        when(useCase.overview(DAY, ScopePath.parse("vn.xanh_ha_noi"))).thenReturn(List.of(
                new FleetDailyRollup(DAY, ScopePath.parse("vn.xanh_ha_noi"),
                        95, 80, 10, 5, 85, 10, 3, 1, 1, null, null, 120, 100, 30)));

        mockMvc.perform(get("/reports/fleet-overview").param("date", "2026-09-08").param("scope_path", "vn.xanh_ha_noi"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].scope_path").value("vn.xanh_ha_noi"))
                .andExpect(jsonPath("$[0].total_vehicles").value(95))
                .andExpect(jsonPath("$[0].unassigned_over_7d").value(3))
                .andExpect(jsonPath("$[0].added_7d").value(nullValue()))
                .andExpect(jsonPath("$[0].total_drivers").value(120))
                .andExpect(jsonPath("$[0].drivers_unassigned").value(30))
                .andExpect(jsonPath("$[0].active_rate").value(0.8421));   // 80 / 95, 4 decimals
    }

    @Test
    @DisplayName("a scope with 0 vehicles returns active_rate null, not 0 and not an error")
    void activeRateIsNullWithoutVehicles() throws Exception {
        when(useCase.overview(DAY, ScopePath.parse("vn.empty"))).thenReturn(List.of(
                new FleetDailyRollup(DAY, ScopePath.parse("vn.empty"),
                        0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0)));

        mockMvc.perform(get("/reports/fleet-overview").param("date", "2026-09-08").param("scope_path", "vn.empty"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].total_vehicles").value(0))
                .andExpect(jsonPath("$[0].active_rate").value(nullValue()));
    }

    @Test
    @DisplayName("missing date returns 422 envelope, use case not called")
    void missingDateIs422() throws Exception {
        mockMvc.perform(get("/reports/fleet-overview").param("scope_path", "vn"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.errors[0]").value(containsString("date")));
        verify(useCase, never()).overview(any(), any());
    }

    @Test
    @DisplayName("scope_path with uppercase, hyphen or SQL is rejected with 422 before reaching the DB")
    void invalidScopeIs422() throws Exception {
        for (String bad : List.of("VN.Xanh", "vn.xanh-ha-noi", "vn'; DROP TABLE x;--", "vn..x")) {
            mockMvc.perform(get("/reports/fleet-overview").param("date", "2026-09-08").param("scope_path", bad))
                    .andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.errors[0]").value(containsString("scope_path")));
        }
        verify(useCase, never()).overview(any(), any());
    }

    @Test
    @DisplayName("unparseable date returns 422, not 500")
    void badDateIs422() throws Exception {
        mockMvc.perform(get("/reports/fleet-overview").param("date", "08/09/2026").param("scope_path", "vn"))
                .andExpect(status().isUnprocessableEntity());
    }
}

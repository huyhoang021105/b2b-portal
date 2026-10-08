package com.company.report.unit;

import com.company.report.access.adapter.in.AccessExceptionHandler;
import com.company.report.access.adapter.in.ReportCallerFilter;
import com.company.report.access.application.usecase.ReportAccessService;
import com.company.report.access.domain.ScopeGrant;
import com.company.report.access.domain.ScopeMode;
import com.company.report.fleet.adapter.in.FleetTrendController;
import com.company.report.fleet.application.port.FleetOverviewUseCase;
import com.company.report.fleet.domain.FleetDailyRollup;
import com.company.report.shared.ScopePath;
import com.company.report.shared.adapter.in.GlobalExceptionHandler;
import com.company.report.shared.application.ReportMetaService;
import com.company.report.shared.application.port.ReportMetaReader;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class FleetTrendControllerTest {

    private static final ScopePath XANH = ScopePath.parse("vn.xanh_ha_noi");
    private static final LocalDate TO = LocalDate.of(2026, 9, 22);

    private MockMvc mockMvc;
    private FleetOverviewUseCase useCase;

    @BeforeEach
    void setUp() {
        useCase = mock(FleetOverviewUseCase.class);
        ReportAccessService access = new ReportAccessService(
                (user, at) -> List.of(new ScopeGrant(XANH, ScopeMode.SELF_ONLY)), Clock.systemUTC());
        ReportMetaReader builds = (job, day) -> day.equals(TO)
                ? Optional.of(new ReportMetaReader.Build(Instant.parse("2026-09-23T02:05:00Z"), 1)) : Optional.empty();
        // Same date format as the app (Spring Boot turns WRITE_DATES_AS_TIMESTAMPS off).
        ObjectMapper json = new ObjectMapper().registerModule(new JavaTimeModule())
                .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
        mockMvc = MockMvcBuilders.standaloneSetup(
                        new FleetTrendController(useCase, access, new ReportMetaService(builds, Clock.systemUTC())))
                .setControllerAdvice(new AccessExceptionHandler(), new GlobalExceptionHandler())
                .setMessageConverters(new MappingJackson2HttpMessageConverter(json))
                .addFilters(new ReportCallerFilter("t:1", json))
                .build();
    }

    @Test
    @DisplayName("the requested scope's own row per day, oldest first, with meta of the 'to' day")
    void returnsSeries() throws Exception {
        when(useCase.trend(XANH, LocalDate.of(2026, 9, 21), TO)).thenReturn(List.of(
                row(LocalDate.of(2026, 9, 21), 94), row(TO, 95)));

        mockMvc.perform(trend("2026-09-21", "2026-09-22", "vn.xanh_ha_noi"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].snapshot_date").value("2026-09-21"))
                .andExpect(jsonPath("$.data[1].total_vehicles").value(95))
                .andExpect(jsonPath("$.meta.revision").value(1));
    }

    @Test
    @DisplayName("more than 365 days, or from after to: 422 before any query")
    void rangeLimits() throws Exception {
        mockMvc.perform(trend("2025-09-22", "2026-09-22", "vn.xanh_ha_noi"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.errors[0]").value(containsString("365")));
        mockMvc.perform(trend("2026-09-22", "2026-09-21", "vn.xanh_ha_noi")).andExpect(status().isUnprocessableEntity());
        mockMvc.perform(trend("2025-09-23", "2026-09-22", "vn.xanh_ha_noi")).andExpect(status().isOk());
        verify(useCase, times(1)).trend(any(), any(), any());
    }

    @Test
    @DisplayName("a child of a SELF_ONLY grant is out of scope: 403")
    void childOfSelfOnlyIsForbidden() throws Exception {
        mockMvc.perform(trend("2026-09-21", "2026-09-22", "vn.xanh_ha_noi.cau_giay")).andExpect(status().isForbidden());
        verify(useCase, never()).trend(any(), any(), any());
    }

    private static FleetDailyRollup row(LocalDate day, int total) {
        return new FleetDailyRollup(day, XANH, total, total, 0, 0, total, 0, 0, 0, 0, 0, 0, 0, 0, 0);
    }

    private static MockHttpServletRequestBuilder trend(String from, String to, String scope) {
        return get("/reports/fleet-trend").header("Authorization", "Bearer t")
                .param("from", from).param("to", to).param("scope_path", scope);
    }
}

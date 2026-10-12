package com.company.report.unit;

import com.company.report.errorcase.adapter.in.ErrorCaseResponse;
import com.company.report.access.adapter.in.ReportCallerFilter;
import com.company.report.access.application.usecase.ReportAccessService;
import com.company.report.access.domain.ScopeFilter;
import com.company.report.shared.Ratio;
import com.company.report.shared.ScopePath;
import com.company.report.shared.adapter.in.GlobalExceptionHandler;
import com.company.report.telemetry.adapter.in.TelemetryController;
import com.company.report.telemetry.application.port.TelemetryQueryUseCase;
import com.company.report.telemetry.domain.TelemetryDailyRollup;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;

import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class J2ReportContractTest {
    private final LocalDate day = LocalDate.of(2026, 9, 22);
    private final TelemetryQueryUseCase query = mock(TelemetryQueryUseCase.class);
    private final ReportAccessService access = mock(ReportAccessService.class);
    private final org.springframework.test.web.servlet.MockMvc mvc = MockMvcBuilders
            .standaloneSetup(new TelemetryController(query, access)).setControllerAdvice(new GlobalExceptionHandler())
            .setMessageConverters(new MappingJackson2HttpMessageConverter(new ObjectMapper().findAndRegisterModules()
                    .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS))).build();

    @Test
    void returnsSnakeCaseArrayAndOnlyTheRequestedSubtree() throws Exception {
        var filter = new ScopeFilter(ScopePath.parse("vn.hn"), true);
        when(access.filterFor(7005, filter.path())).thenReturn(filter);
        when(query.listRollups(day, filter)).thenReturn(List.of(
                new TelemetryDailyRollup("1", day, ScopePath.parse("vn.hn"), 2, 1, Ratio.from(1L, 2L).orElseThrow(), 90.0),
                new TelemetryDailyRollup("2", day, ScopePath.parse("vn.hn.empty"), 0, 0, null, null)));
        mvc.perform(get("/reports/telemetry-overview").requestAttr(ReportCallerFilter.CALLER, 7005L)
                        .param("date", day.toString()).param("scope_path", "vn.hn"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].rollup_date").value(day.toString()))
                .andExpect(jsonPath("$[0].scope_path").value("vn.hn"))
                .andExpect(jsonPath("$[0].reporting_rate_pct").value(50.0))
                .andExpect(jsonPath("$[0].vehicles_total").value(2))
                .andExpect(jsonPath("$[1].reporting_rate_pct").value(org.hamcrest.Matchers.nullValue()))
                .andExpect(jsonPath("$[1].avg_soh_pct").value(org.hamcrest.Matchers.nullValue()))
                .andExpect(jsonPath("$[0].scopePath").doesNotExist());
        verify(query).listRollups(day, filter);
    }

    @Test
    void rejectsMissingOrInvalidFiltersBeforeQuerying() throws Exception {
        mvc.perform(get("/reports/telemetry-overview")).andExpect(status().isBadRequest());
        for (String scope : List.of("VN.hn", "vn..hn", "vn.hn.", "vn';DROP TABLE x;--")) {
            mvc.perform(get("/reports/telemetry-overview").param("date", day.toString()).param("scope_path", scope))
                    .andExpect(status().isUnprocessableEntity());
        }
        mvc.perform(get("/reports/telemetry-overview").param("date", "22/09/2026").param("scope_path", "vn"))
                .andExpect(status().isUnprocessableEntity());
        verifyNoInteractions(query);
    }

    @Test
    void errorCaseFieldsUseTheSameSnakeCaseContract() {
        var json = new ObjectMapper().valueToTree(new ErrorCaseResponse("1", "fp", "OUTBOX_EVENT", "relay",
                "broker_unavailable", "P1", "NEW", 3, null, null));
        assertEquals("broker_unavailable", json.get("error_code").asText());
        assertEquals(3, json.get("occurrence_count").asInt());
        assertTrue(json.has("first_seen_at"));
        assertFalse(json.has("errorCode"));
    }
}

package com.company.report.unit;

import com.company.report.errorcase.adapter.out.InMemoryRequestHourlyRollupRepositoryAdapter;
import com.company.report.errorcase.application.usecase.RequestHourlyRollupService;
import com.company.report.errorcase.domain.RequestHourlyRollup;
import com.company.report.shared.adapter.out.InMemoryJobRunRecorder;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class RequestHourlyRollupServiceTest {

    private InMemoryRequestHourlyRollupRepositoryAdapter repositoryAdapter;
    private RequestHourlyRollupService service;

    @BeforeEach
    void setUp() {
        repositoryAdapter = new InMemoryRequestHourlyRollupRepositoryAdapter();
        service = new RequestHourlyRollupService(repositoryAdapter, new InMemoryJobRunRecorder());
    }

    @Test
    @DisplayName("Should retrieve hourly rollups from repository")
    void shouldRetrieveRollups() {
        Instant hour = Instant.parse("2026-09-24T10:00:00Z");
        RequestHourlyRollup record = new RequestHourlyRollup(
                hour, "api-gateway", "/api/v1/orders", "NONE",
                100, 5, new BigDecimal("5.00"), 3, 2, 0, 120, 350, 500
        );
        repositoryAdapter.save(record);

        List<RequestHourlyRollup> results = service.getRollupsByHour(hour);
        assertEquals(1, results.size());
        assertEquals("api-gateway", results.get(0).component());
        assertEquals(100, results.get(0).totalRequests());
    }
}

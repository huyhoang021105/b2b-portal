package com.company.report.unit;

import com.company.report.errorcase.adapter.out.InMemoryErrorCaseRepositoryAdapter;
import com.company.report.errorcase.application.usecase.ErrorCaseService;
import com.company.report.errorcase.domain.ErrorCase;
import com.company.report.errorcase.domain.ErrorCaseStatus;
import com.company.report.errorcase.domain.ErrorSeverity;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ErrorCaseServiceTest {

    private final InMemoryErrorCaseRepositoryAdapter repositoryAdapter =
            new InMemoryErrorCaseRepositoryAdapter(List.of(
                    new ErrorCase(
                            "ec-1",
                            "fp-1",
                            "vehicle_command",
                            "lock_service",
                            "ERR_LOCK_TIMEOUT",
                            ErrorSeverity.P1,
                            ErrorCaseStatus.NEW,
                            5,
                            Instant.parse("2026-09-23T00:00:00Z"),
                            Instant.parse("2026-09-23T01:00:00Z")
                    ),
                    new ErrorCase(
                            "ec-2",
                            "fp-2",
                            "export_job",
                            "csv_exporter",
                            "ERR_OUT_OF_MEMORY",
                            ErrorSeverity.P2,
                            ErrorCaseStatus.IN_PROGRESS,
                            1,
                            Instant.parse("2026-09-23T02:00:00Z"),
                            Instant.parse("2026-09-23T02:00:00Z")
                    )
            ));

    private final ErrorCaseService service = new ErrorCaseService(repositoryAdapter);

    @Test
    @DisplayName("listErrorCases returns all stored error cases")
    void shouldListAllErrorCases() {
        var result = service.listErrorCases();
        assertEquals(2, result.size());
    }

    @Test
    @DisplayName("findByComponent filters cases by component name")
    void shouldFilterByComponent() {
        var result = service.findByComponent("lock_service");
        assertEquals(1, result.size());
        assertEquals("ERR_LOCK_TIMEOUT", result.get(0).getErrorCode());
    }
}

package com.company.report.unit;

import com.company.report.telemetry.adapter.out.PostgresTelemetryRollupRepositoryAdapter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.JdbcTemplate;

import java.sql.Date;
import java.time.LocalDate;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PostgresTelemetryRollupRepositoryAdapterTest {

    @Mock
    private JdbcTemplate jdbcTemplate;

    private PostgresTelemetryRollupRepositoryAdapter adapter;

    @BeforeEach
    void setUp() {
        adapter = new PostgresTelemetryRollupRepositoryAdapter(jdbcTemplate);
    }

    @Test
    @DisplayName("executeRollup delegates solely to rpt.telemetry_daily_rollup query without touching ops.job_run_log")
    void testExecuteRollupNoJobLogInteraction() {
        LocalDate date = LocalDate.of(2026, 9, 23);
        UUID jobRunId = UUID.randomUUID();

        when(jdbcTemplate.update(anyString(), any(Date.class), any(Date.class), any(Date.class), eq(jobRunId)))
                .thenReturn(7);

        int rows = adapter.executeRollup(date, jobRunId);

        assertEquals(7, rows);
        ArgumentCaptor<String> sqlCaptor = ArgumentCaptor.forClass(String.class);
        verify(jdbcTemplate).update(
                sqlCaptor.capture(),
                eq(Date.valueOf(date)),
                eq(Date.valueOf(date)),
                eq(Date.valueOf(date)),
                eq(jobRunId)
        );

        String sql = sqlCaptor.getValue();
        assertTrue(sql.contains("INSERT INTO rpt.telemetry_daily_rollup"));
        assertTrue(sql.contains("FROM scopes s"));

        // Verify adapter does NOT touch ops.job_run_log
        verifyNoMoreInteractions(jdbcTemplate);
    }

    @Test
    @DisplayName("executeRollup throws NullPointerException if date is null")
    void testExecuteRollupNullDate() {
        assertThrows(NullPointerException.class, () -> adapter.executeRollup(null, UUID.randomUUID()));
    }
}

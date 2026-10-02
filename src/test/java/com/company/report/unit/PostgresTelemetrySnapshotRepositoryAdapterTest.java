package com.company.report.unit;

import com.company.report.telemetry.adapter.out.PostgresTelemetrySnapshotRepositoryAdapter;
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
class PostgresTelemetrySnapshotRepositoryAdapterTest {

    @Mock
    private JdbcTemplate jdbcTemplate;

    private PostgresTelemetrySnapshotRepositoryAdapter adapter;

    @BeforeEach
    void setUp() {
        adapter = new PostgresTelemetrySnapshotRepositoryAdapter(jdbcTemplate);
    }

    @Test
    @DisplayName("executeSnapshot delegates solely to rpt.telemetry_daily_snapshot query without touching ops.job_run_log")
    void testExecuteSnapshotNoJobLogInteraction() {
        LocalDate date = LocalDate.of(2026, 9, 23);
        UUID jobRunId = UUID.randomUUID();

        when(jdbcTemplate.update(anyString(), any(Date.class), any(Date.class), eq(jobRunId), any(Date.class), any(Date.class)))
                .thenReturn(180);

        int rows = adapter.executeSnapshot(date, jobRunId);

        assertEquals(180, rows);
        ArgumentCaptor<String> sqlCaptor = ArgumentCaptor.forClass(String.class);
        verify(jdbcTemplate).update(
                sqlCaptor.capture(),
                eq(Date.valueOf(date)),
                eq(Date.valueOf(date)),
                eq(jobRunId),
                eq(Date.valueOf(date)),
                eq(Date.valueOf(date))
        );

        String sql = sqlCaptor.getValue();
        assertTrue(sql.contains("INSERT INTO rpt.telemetry_daily_snapshot"));
        assertTrue(sql.contains("FROM ops.ingest_event"));

        // Verify adapter does NOT touch ops.job_run_log
        verifyNoMoreInteractions(jdbcTemplate);
    }

    @Test
    @DisplayName("executeSnapshot throws NullPointerException if date is null")
    void testExecuteSnapshotNullDate() {
        assertThrows(NullPointerException.class, () -> adapter.executeSnapshot(null, UUID.randomUUID()));
    }
}

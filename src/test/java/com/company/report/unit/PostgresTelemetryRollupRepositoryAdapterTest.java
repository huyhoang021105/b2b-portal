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
import java.sql.Connection;
import javax.sql.DataSource;
import java.time.LocalDate;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PostgresTelemetryRollupRepositoryAdapterTest {

    @Mock
    private JdbcTemplate jdbcTemplate;

    private PostgresTelemetryRollupRepositoryAdapter adapter;

    @BeforeEach
    void setUp() throws Exception {
        var dataSource = mock(DataSource.class);
        lenient().when(dataSource.getConnection()).thenReturn(mock(Connection.class));
        when(jdbcTemplate.getDataSource()).thenReturn(dataSource);
        adapter = new PostgresTelemetryRollupRepositoryAdapter(jdbcTemplate);
        clearInvocations(jdbcTemplate);
    }

    @Test
    @DisplayName("executeRollup writes rollup and revision without owning job logs")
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

        verify(jdbcTemplate).update(contains("ops.dataset_revision"), eq("telemetry_daily_rollup"), eq(date));
        // Version is atomic with the dataset; the writer does not own job lifecycle logs.
        verifyNoMoreInteractions(jdbcTemplate);
    }

    @Test
    @DisplayName("executeRollup throws NullPointerException if date is null")
    void testExecuteRollupNullDate() {
        assertThrows(NullPointerException.class, () -> adapter.executeRollup(null, UUID.randomUUID()));
    }
}

package com.company.report.unit;

import com.company.report.errorcase.adapter.out.PostgresRequestHourlyRollupRepositoryAdapter;
import com.company.report.errorcase.domain.RequestHourlyRollup;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class PostgresRequestHourlyRollupRepositoryAdapterTest {

    @Mock
    private JdbcTemplate jdbcTemplate;

    private PostgresRequestHourlyRollupRepositoryAdapter adapter;

    @BeforeEach
    void setUp() {
        adapter = new PostgresRequestHourlyRollupRepositoryAdapter(jdbcTemplate);
    }

    @Test
    @DisplayName("executeHourlyRollup passes correct SQL and timestamp arguments to jdbcTemplate")
    void testExecuteHourlyRollup() {
        Instant startHour = Instant.parse("2026-09-24T10:00:00Z");
        Instant endHour = Instant.parse("2026-09-24T11:00:00Z");
        UUID run = UUID.randomUUID();

        when(jdbcTemplate.update(anyString(), eq(run), any(Timestamp.class), any(Timestamp.class))).thenReturn(15);

        int rows = adapter.executeHourlyRollup(startHour, endHour, run);

        assertEquals(15, rows);
        ArgumentCaptor<String> sqlCaptor = ArgumentCaptor.forClass(String.class);
        verify(jdbcTemplate).update(
                sqlCaptor.capture(),
                eq(run),
                eq(Timestamp.from(startHour)),
                eq(Timestamp.from(endHour))
        );

        String sql = sqlCaptor.getValue();
        assertTrue(sql.contains("rpt.request_hourly_rollup"));
        assertTrue(sql.contains("PERCENTILE_CONT(0.50)"));
        assertTrue(sql.contains("PERCENTILE_CONT(0.95)"));
        assertTrue(sql.contains("PERCENTILE_CONT(0.99)"));
        assertTrue(sql.contains("ON CONFLICT (bucket_hour, component, route_template, error_category)"));
    }

    @Test
    @DisplayName("findRollupsByHour queries jdbcTemplate with correct timestamp and returns results")
    @SuppressWarnings("unchecked")
    void testFindRollupsByHour() {
        Instant bucketHour = Instant.parse("2026-09-24T10:00:00Z");
        RequestHourlyRollup rollup = new RequestHourlyRollup(
                bucketHour, "api-gateway", "/api/v1/orders", "NONE",
                100, 5, new BigDecimal("5.00"), 3, 2, 0, 120, 350, 500
        );

        when(jdbcTemplate.query(anyString(), any(RowMapper.class), eq(Timestamp.from(bucketHour))))
                .thenReturn(List.of(rollup));

        List<RequestHourlyRollup> results = adapter.findRollupsByHour(bucketHour);

        assertNotNull(results);
        assertEquals(1, results.size());
        assertEquals("api-gateway", results.get(0).component());
    }

    @Test
    @DisplayName("Constructor rejects null JdbcTemplate")
    void testConstructorNullCheck() {
        assertThrows(NullPointerException.class, () -> new PostgresRequestHourlyRollupRepositoryAdapter(null));
    }
}

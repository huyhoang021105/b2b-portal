package com.company.report.unit;

import com.company.report.access.domain.ScopeFilter;
import com.company.report.fleet.adapter.out.CachingFleetDailyRollupQueryAdapter;
import com.company.report.fleet.application.port.FleetDailyRollupQueryPort;
import com.company.report.fleet.domain.FleetDailyRollup;
import com.company.report.shared.ScopePath;
import com.company.report.shared.application.DatasetVersion;
import com.company.report.shared.application.JobNames;
import com.company.report.shared.application.port.DatasetVersionReader;
import com.company.report.shared.application.port.ReportCache;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.QueryTimeoutException;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class CachingFleetDailyRollupQueryAdapterTest {

    private static final LocalDate DAY = LocalDate.of(2026, 8, 24);
    private static final ScopePath VN = ScopePath.parse("vn");
    private static final DatasetVersion V1 = new DatasetVersion(2, 2, Instant.parse("2026-08-25T02:00:00Z"));
    private static final FleetDailyRollup ROW = new FleetDailyRollup(DAY, VN, 10, 8, 1, 1, 7, 3, 1,
            null, 0, null, null, 5, 4, 1);

    private final FleetDailyRollupQueryPort db = mock(FleetDailyRollupQueryPort.class);
    private final ReportCache cache = mock(ReportCache.class);
    private final DatasetVersionReader versions = mock(DatasetVersionReader.class);
    private final ObjectMapper json = new ObjectMapper().registerModule(new JavaTimeModule());
    private final CachingFleetDailyRollupQueryAdapter adapter =
            new CachingFleetDailyRollupQueryAdapter(db, cache, versions, json);

    @Test
    @DisplayName("miss: rows come from the DB and are stored; a later hit returns equal rows without the DB")
    void missThenHit() {
        ScopeFilter filter = new ScopeFilter(VN, true);
        when(versions.current(JobNames.FLEET_DAILY_ROLLUP, DAY, DAY)).thenReturn(V1);
        when(cache.get(eq(JobNames.FLEET_DAILY_ROLLUP), anyString())).thenReturn(Optional.empty());
        when(db.findByDate(DAY, filter)).thenReturn(List.of(ROW));

        assertEquals(List.of(ROW), adapter.findByDate(DAY, filter));

        ArgumentCaptor<String> key = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> value = ArgumentCaptor.forClass(String.class);
        verify(cache).put(eq(JobNames.FLEET_DAILY_ROLLUP), key.capture(), value.capture());
        when(cache.get(JobNames.FLEET_DAILY_ROLLUP, key.getValue())).thenReturn(Optional.of(value.getValue()));

        assertEquals(List.of(ROW), adapter.findByDate(DAY, filter));
        verify(db, times(1)).findByDate(DAY, filter);
    }

    @Test
    @DisplayName("the key holds the dataset version and the access filter: SELF_ONLY and subtree never share")
    void keyHoldsVersionAndFilter() {
        when(versions.current(any(), any(), any())).thenReturn(V1);
        when(cache.get(any(), any())).thenReturn(Optional.empty());

        adapter.findByDate(DAY, new ScopeFilter(VN, true));
        adapter.findByDate(DAY, new ScopeFilter(VN, false));
        when(versions.current(any(), any(), any())).thenReturn(new DatasetVersion(3, 3, Instant.now()));
        adapter.findByDate(DAY, new ScopeFilter(VN, true));

        ArgumentCaptor<String> keys = ArgumentCaptor.forClass(String.class);
        verify(cache, times(3)).put(any(), keys.capture(), any());
        List<String> k = keys.getAllValues();
        assertTrue(k.get(0).contains(V1.token()), k.get(0));
        assertNotEquals(k.get(0), k.get(1), "SELF_ONLY vs subtree");
        assertNotEquals(k.get(0), k.get(2), "new build of the day");
    }

    @Test
    @DisplayName("trend keys use the version of the whole range and the exact scope")
    void trendKeyUsesRangeVersion() {
        LocalDate from = DAY.minusDays(6);
        when(versions.current(JobNames.FLEET_DAILY_ROLLUP, from, DAY)).thenReturn(V1);
        when(cache.get(any(), any())).thenReturn(Optional.empty());
        when(db.findTrend(VN, from, DAY)).thenReturn(List.of(ROW));

        assertEquals(List.of(ROW), adapter.findTrend(VN, from, DAY));

        ArgumentCaptor<String> key = ArgumentCaptor.forClass(String.class);
        verify(cache).put(eq(JobNames.FLEET_DAILY_ROLLUP), key.capture(), any());
        assertTrue(key.getValue().contains(V1.token()) && key.getValue().contains("vn"), key.getValue());
    }

    @Test
    @DisplayName("a DB timeout (503) is thrown as before and nothing is cached")
    void failuresAreNotCached() {
        ScopeFilter filter = new ScopeFilter(VN, true);
        when(versions.current(any(), any(), any())).thenReturn(V1);
        when(cache.get(any(), any())).thenReturn(Optional.empty());
        when(db.findByDate(DAY, filter)).thenThrow(new QueryTimeoutException("slow"));

        assertThrows(QueryTimeoutException.class, () -> adapter.findByDate(DAY, filter));
        verify(cache, never()).put(any(), any(), any());
    }

    @Test
    @DisplayName("an unreadable cached value is a miss: the DB answers")
    void corruptEntryIsAMiss() {
        ScopeFilter filter = new ScopeFilter(VN, false);
        when(versions.current(any(), any(), any())).thenReturn(V1);
        when(cache.get(any(), any())).thenReturn(Optional.of("not json"));
        when(db.findByDate(DAY, filter)).thenReturn(List.of(ROW));

        assertEquals(List.of(ROW), adapter.findByDate(DAY, filter));
    }

    @Test
    @DisplayName("while a rollup run is RUNNING the cache is bypassed: rows read now may be replaced any moment")
    void runningRebuildBypassesTheCache() {
        ScopeFilter filter = new ScopeFilter(VN, true);
        when(versions.current(any(), any(), any())).thenReturn(new DatasetVersion(3, 2, Instant.now()));
        when(db.findByDate(DAY, filter)).thenReturn(List.of(ROW));

        assertEquals(List.of(ROW), adapter.findByDate(DAY, filter));
        verify(cache, never()).get(any(), any());
        verify(cache, never()).put(any(), any(), any());
    }
}

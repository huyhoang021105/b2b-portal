package com.company.report.unit;

import com.company.report.alerting.domain.AlertConditions;
import com.company.report.alerting.domain.Signal;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class AlertConditionsTest {

    private static final List<Integer> FLAT_ONE = List.of(1, 1, 1, 1, 1, 1, 1);

    @Test
    @DisplayName("D1: the threshold is max(3, ceil(5% of vehicles)); exactly at it is a breach, one below is not")
    void unassignedSpikeThreshold() {
        // 90 vehicles: ceil(4.5) = 5 -> breach from median + 5
        assertEquals(Signal.BREACH, AlertConditions.unassignedSpike(6, FLAT_ONE, 90));
        assertEquals(Signal.OK, AlertConditions.unassignedSpike(5, FLAT_ONE, 90));
        // 40 vehicles: ceil(2.0) = 2 < 3 -> the absolute minimum 3 applies
        assertEquals(Signal.BREACH, AlertConditions.unassignedSpike(4, FLAT_ONE, 40));
        assertEquals(Signal.OK, AlertConditions.unassignedSpike(3, FLAT_ONE, 40));
    }

    @Test
    @DisplayName("D1: the baseline is the lower median, so one past spike does not raise it")
    void unassignedSpikeUsesMedian() {
        assertEquals(Signal.BREACH, AlertConditions.unassignedSpike(6, List.of(1, 1, 1, 30), 90));
    }

    @Test
    @DisplayName("D1: missing today is ABSENT; small scope or under 3 days of history is LOW_SAMPLE (NULL is not 0)")
    void unassignedSpikeWithoutData() {
        assertEquals(Signal.ABSENT, AlertConditions.unassignedSpike(null, FLAT_ONE, 90));
        assertEquals(Signal.LOW_SAMPLE, AlertConditions.unassignedSpike(9, FLAT_ONE, 19));
        assertEquals(Signal.LOW_SAMPLE, AlertConditions.unassignedSpike(9, Arrays.asList(null, null, 1, 1), 90));
    }

    @Test
    @DisplayName("D2: the threshold is max(3, ceil(3% of vehicles at D-1))")
    void removedSpikeThreshold() {
        assertEquals(Signal.OK, AlertConditions.removedSpike(2, 90));
        assertEquals(Signal.BREACH, AlertConditions.removedSpike(3, 90));
        assertEquals(Signal.OK, AlertConditions.removedSpike(5, 190), "ceil(5.7) = 6");
        assertEquals(Signal.BREACH, AlertConditions.removedSpike(6, 190));
    }

    @Test
    @DisplayName("D2: NULL removed_1d (no D-1) is ABSENT, a scope under 20 vehicles is LOW_SAMPLE")
    void removedSpikeWithoutData() {
        assertEquals(Signal.ABSENT, AlertConditions.removedSpike(null, 90));
        assertEquals(Signal.LOW_SAMPLE, AlertConditions.removedSpike(10, 19));
    }

    @Test
    @DisplayName("D3: equal totals are OK; a difference or a missing row of a built day is a breach; not built is ABSENT")
    void totalsMatch() {
        assertEquals(Signal.OK, AlertConditions.totalsMatch(95, 95, true));
        assertEquals(Signal.BREACH, AlertConditions.totalsMatch(95, 94, true));
        assertEquals(Signal.BREACH, AlertConditions.totalsMatch(95, null, true));
        assertEquals(Signal.ABSENT, AlertConditions.totalsMatch(95, null, false));
    }
}

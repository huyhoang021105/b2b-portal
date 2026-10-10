package com.company.report.alerting.domain;

import java.util.List;
import java.util.Objects;

/**
 * Turns one observation of a data rule into a {@link Signal}. Integer arithmetic only: no ratio is divided,
 * so an empty scope can never produce Infinity/NaN. NULL is never read as 0: a missing value or baseline is
 * ABSENT or LOW_SAMPLE, not OK.
 * <p>
 * Thresholds scale with the scope ({@code max(absolute, percent of the vehicles)}) so a region of 90 vehicles
 * and the whole country of 190 are judged alike. Values chosen on the golden data (it must stay quiet) and
 * measured on incidents.yaml, see docs/alerts/metrics.md.
 */
public final class AlertConditions {

    /** Below this many vehicles a scope is too small to judge (min_sample). */
    public static final int MIN_VEHICLES = 20;
    /** Days of history the D1 baseline needs before it can judge. */
    public static final int MIN_BASELINE_DAYS = 3;
    public static final int D1_MIN_INCREASE = 3;
    public static final int D1_PERCENT_OF_VEHICLES = 5;
    public static final int D2_MIN_REMOVED = 3;
    public static final int D2_PERCENT_OF_VEHICLES = 3;

    private AlertConditions() {
    }

    /**
     * D1: today's unassigned_over_7d against the median of the previous days (up to 7).
     *
     * @param current  today's value, null if the rollup row is missing
     * @param previous previous days' values, oldest first, nulls for missing days
     * @param vehicles total_vehicles of the scope today
     */
    public static Signal unassignedSpike(Integer current, List<Integer> previous, int vehicles) {
        Objects.requireNonNull(previous, "previous must not be null");
        if (current == null) {
            return Signal.ABSENT;
        }
        if (vehicles < MIN_VEHICLES) {
            return Signal.LOW_SAMPLE;
        }
        List<Integer> baseline = previous.stream().filter(Objects::nonNull).sorted().toList();
        if (baseline.size() < MIN_BASELINE_DAYS) {
            return Signal.LOW_SAMPLE;
        }
        int median = baseline.get((baseline.size() - 1) / 2);   // lower median: integers, no rounding
        int threshold = Math.max(D1_MIN_INCREASE, percentCeil(D1_PERCENT_OF_VEHICLES, vehicles));
        return current - median >= threshold ? Signal.BREACH : Signal.OK;
    }

    /**
     * D2: vehicles removed since D-1 against the size of the scope at D-1.
     *
     * @param removed        removed_1d, null when D-1 was not built (unknown, not 0)
     * @param vehiclesBefore total_vehicles of the scope at D-1
     */
    public static Signal removedSpike(Integer removed, int vehiclesBefore) {
        if (removed == null) {
            return Signal.ABSENT;
        }
        if (vehiclesBefore < MIN_VEHICLES) {
            return Signal.LOW_SAMPLE;
        }
        int threshold = Math.max(D2_MIN_REMOVED, percentCeil(D2_PERCENT_OF_VEHICLES, vehiclesBefore));
        return removed >= threshold ? Signal.BREACH : Signal.OK;
    }

    /**
     * D3: J1 and J2 must report the same number of vehicles for the same day and scope (decision 006 §5.1).
     *
     * @param telemetryBuilt the telemetry rollup job succeeded for the day; if not, its lateness belongs to
     *                       the freshness rules, not to a mismatch
     * @param telemetryTotal vehicles_total, null when the row is missing although the job succeeded
     */
    public static Signal totalsMatch(int fleetTotal, Integer telemetryTotal, boolean telemetryBuilt) {
        if (!telemetryBuilt) {
            return Signal.ABSENT;
        }
        return telemetryTotal != null && telemetryTotal == fleetTotal ? Signal.OK : Signal.BREACH;
    }

    /** ceil(percent * of / 100) for non-negative numbers. */
    static int percentCeil(int percent, int of) {
        return (percent * of + 99) / 100;
    }
}

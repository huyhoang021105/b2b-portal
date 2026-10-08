package com.company.report.alerting.application.port;

import java.time.LocalDate;
import java.util.List;

/** The rollup numbers the data rules D1–D3 watch, per day and scope. */
public interface RollupMetricsReader {

    /** Every fleet rollup row of [from, to], ordered by scope then day. */
    List<ScopeDay> read(LocalDate from, LocalDate to);

    /**
     * @param removed1d      null when D-1 was not built
     * @param telemetryTotal J2 vehicles_total of the same day and scope, null if the row is missing
     * @param telemetryBuilt the telemetry rollup job succeeded for the day
     */
    record ScopeDay(LocalDate day, String scopePath, int totalVehicles, int unassignedOver7d, Integer removed1d,
                    Integer telemetryTotal, boolean telemetryBuilt) {
    }
}

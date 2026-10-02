package com.company.report.fleet.application.port;

import java.time.LocalDate;
import java.util.UUID;

public interface FleetDailyRollupWriterPort {

    /**
     * Recomputes the rollup of {@code day} from rpt.vehicle_daily_snapshot for every tenant node and
     * replaces the stored rows of that day in one transaction (decision 008, Phase 4).
     *
     * @return number of rollup rows written (one per tenant node)
     */
    int replaceDay(LocalDate day, UUID jobRunId);
}

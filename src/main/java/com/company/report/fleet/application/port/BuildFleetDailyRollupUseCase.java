package com.company.report.fleet.application.port;

import java.time.LocalDate;

/** Job fleet_daily_rollup: builds rpt.fleet_daily_rollup for one day. */
public interface BuildFleetDailyRollupUseCase {

    /** @return number of rows written */
    int build(LocalDate day);
}

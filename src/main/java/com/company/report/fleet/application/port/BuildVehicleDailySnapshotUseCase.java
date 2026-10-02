package com.company.report.fleet.application.port;

import java.time.LocalDate;

/** Job fleet_vehicle_snapshot: builds rpt.vehicle_daily_snapshot for one day. */
public interface BuildVehicleDailySnapshotUseCase {

    /** @return number of rows written */
    int build(LocalDate day);
}

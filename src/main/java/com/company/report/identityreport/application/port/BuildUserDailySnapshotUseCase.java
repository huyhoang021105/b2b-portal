package com.company.report.identityreport.application.port;

import java.time.LocalDate;

/** Job user_daily_snapshot: builds rpt.user_daily_snapshot for one day. */
public interface BuildUserDailySnapshotUseCase {

    /** @return number of rows written */
    int build(LocalDate day);
}

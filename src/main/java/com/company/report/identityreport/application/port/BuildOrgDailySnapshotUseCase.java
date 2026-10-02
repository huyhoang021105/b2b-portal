package com.company.report.identityreport.application.port;

import java.time.LocalDate;

/** Job org_daily_snapshot: builds rpt.org_daily_snapshot for one day. */
public interface BuildOrgDailySnapshotUseCase {

    /** @return number of rows written */
    int build(LocalDate day);
}

package com.company.report.identityreport.application.port;

import java.time.LocalDate;
import java.util.UUID;

public interface OrgDailySnapshotWriterPort {

    /**
     * Computes one row per organization existing at the end of {@code day} (decision 008, "Organization")
     * and replaces the stored rows of that day in one transaction.
     *
     * @param compareWithPreviousDay false on the first day ever built: is_new is then false for every org
     * @return number of rows written
     */
    int replaceDay(LocalDate day, boolean compareWithPreviousDay, UUID jobRunId);
}

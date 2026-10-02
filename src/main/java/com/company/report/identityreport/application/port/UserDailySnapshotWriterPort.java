package com.company.report.identityreport.application.port;

import java.time.LocalDate;
import java.util.UUID;

public interface UserDailySnapshotWriterPort {

    /**
     * Computes one row per user account existing at the end of {@code day} (decision 008, "User") and
     * replaces the stored rows of that day in one transaction.
     *
     * @return number of rows written
     */
    int replaceDay(LocalDate day, UUID jobRunId);
}

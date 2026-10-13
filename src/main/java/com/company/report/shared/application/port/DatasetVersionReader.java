package com.company.report.shared.application.port;

import com.company.report.shared.application.DatasetVersion;

import java.time.LocalDate;

/** Current {@link DatasetVersion} of one job's output. */
public interface DatasetVersionReader {

    /** Version of what {@code jobName} wrote for the days of [from, to]. */
    DatasetVersion current(String jobName, LocalDate from, LocalDate to);
}

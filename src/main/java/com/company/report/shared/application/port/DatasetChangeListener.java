package com.company.report.shared.application.port;

import java.time.LocalDate;

/**
 * Told after a job's SUCCESS is committed that its rows of {@code day} changed, e.g. to drop cached reports.
 * Best effort: correctness never depends on it, because cached entries are keyed by the dataset version.
 */
public interface DatasetChangeListener {

    void datasetChanged(String jobName, LocalDate day);
}

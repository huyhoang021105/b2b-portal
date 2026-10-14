package com.company.report.shared.application.port;

import java.time.LocalDate;

/** Records that a dataset's day was rewritten; read back as {@code DatasetVersion.revision()}. */
public interface DatasetRevisionWriter {

    /**
     * Adds one revision to {@code dataset} on {@code day}. Must run inside the transaction that writes the data,
     * so the revision commits with it and a rollback leaves none.
     *
     * @throws IllegalStateException when no transaction is active
     */
    void bump(String dataset, LocalDate day);
}

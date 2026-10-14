package com.company.report.errorcase.domain;

import java.time.Instant;
import java.util.List;
import java.util.Objects;

/** Rows and authorization/filter context from one read transaction. */
public record ActionListExport(List<ErrorCase> rows, ActionListQuery query, Instant readTransactionStartedAt, long revision, Instant dataAsOf) {
    public ActionListExport {
        rows = List.copyOf(rows);
        Objects.requireNonNull(query, "query");
        Objects.requireNonNull(readTransactionStartedAt, "readTransactionStartedAt");
    }
}

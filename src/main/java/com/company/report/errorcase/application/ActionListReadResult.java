package com.company.report.errorcase.application;

import com.company.report.shared.application.DatasetVersion;
import com.company.report.errorcase.domain.ErrorCase;
import java.time.Instant;
import java.util.List;

public record ActionListReadResult(List<ErrorCase> items, String nextCursor, Instant readTransactionStartedAt, DatasetVersion version) {
    public ActionListReadResult { items = List.copyOf(items); }
}

package com.company.report.errorcase.application;

import com.company.report.errorcase.domain.ErrorCase;
import java.time.Instant;
import java.util.List;

public record ActionListReadResult(List<ErrorCase> items, String nextCursor, Instant readTransactionStartedAt) {
    public ActionListReadResult { items = List.copyOf(items); }
}

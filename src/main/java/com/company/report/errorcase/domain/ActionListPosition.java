package com.company.report.errorcase.domain;

import java.time.Instant;
import java.util.Objects;

/** Internal keyset position; case IDs are VARCHAR, not numeric IDs. */
public record ActionListPosition(ActionListSort sort, Instant value, String caseId) {
    public ActionListPosition {
        Objects.requireNonNull(sort, "sort");
        if (caseId == null || caseId.isBlank() || caseId.length() > 50)
            throw new IllegalArgumentException("invalid case id");
        if (sort == ActionListSort.LAST_SEEN_DESC && value == null
                || sort == ActionListSort.CASE_ID && value != null)
            throw new IllegalArgumentException("invalid sort value");
    }
}

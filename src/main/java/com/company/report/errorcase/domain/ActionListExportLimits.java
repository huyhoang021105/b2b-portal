package com.company.report.errorcase.domain;

import java.time.Duration;
import java.util.Objects;

public record ActionListExportLimits(int maxRows, int maxBytes, Duration timeout, Duration queryTimeout) {
    public ActionListExportLimits {
        if (maxRows < 1 || maxRows > 10_000) throw new IllegalArgumentException("export max rows must be 1..10000");
        if (maxBytes < 1024 || maxBytes > 67_108_864) throw new IllegalArgumentException("export max bytes must be 1024..67108864");
        validate(timeout);
        validate(queryTimeout);
        if (queryTimeout.compareTo(timeout) > 0) throw new IllegalArgumentException("query timeout exceeds export timeout");
    }

    private static void validate(Duration value) {
        Objects.requireNonNull(value, "timeout");
        if (value.toMillis() < 1 || value.compareTo(Duration.ofMinutes(5)) > 0)
            throw new IllegalArgumentException("export timeouts must be 1ms..5min");
    }
}

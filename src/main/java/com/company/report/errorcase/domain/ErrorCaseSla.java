package com.company.report.errorcase.domain;

import com.company.report.shared.ScopePath;
import java.time.Instant;
import java.util.*;

public record ErrorCaseSla(Map<ErrorSeverity, Integer> hours, Map<String, BusinessCalendar> calendars) {
    public ErrorCaseSla {
        hours = Map.copyOf(hours);
        calendars = Map.copyOf(calendars);
        for (ErrorSeverity severity : ErrorSeverity.values())
            if (hours.getOrDefault(severity, 0) <= 0) throw new IllegalArgumentException("missing positive SLA hours");
        calendars.keySet().forEach(ScopePath::parse);
    }
    public Instant dueAt(String tenant, ErrorSeverity severity, Instant since) {
        if (tenant == null) throw new IllegalStateException("error event requires a tenant SLA calendar");
        BusinessCalendar calendar = calendars.entrySet().stream()
                .filter(e -> tenant.equals(e.getKey()) || tenant.startsWith(e.getKey() + "."))
                .max(Comparator.comparingInt(e -> e.getKey().length())).map(Map.Entry::getValue)
                .orElseThrow(() -> new IllegalStateException("tenant SLA calendar is not configured"));
        return calendar.addHours(since, hours.get(severity));
    }
}

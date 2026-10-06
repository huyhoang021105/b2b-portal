package com.company.report.errorcase.domain;

import java.time.*;
import java.util.*;

public record BusinessCalendar(ZoneId zone, Set<DayOfWeek> workingDays,
                               List<Window> windows, Set<LocalDate> holidays) {
    public record Window(LocalTime start, LocalTime end) {
        public Window {
            if (start == null || end == null || !start.isBefore(end))
                throw new IllegalArgumentException("business window must have start < end on the same day");
        }
    }
    public BusinessCalendar {
        Objects.requireNonNull(zone);
        workingDays = Set.copyOf(workingDays);
        windows = windows.stream().sorted(Comparator.comparing(Window::start)).toList();
        holidays = Set.copyOf(holidays);
        if (workingDays.isEmpty() || windows.isEmpty()) throw new IllegalArgumentException("business calendar is empty");
        for (int i = 1; i < windows.size(); i++)
            if (windows.get(i).start().isBefore(windows.get(i - 1).end()))
                throw new IllegalArgumentException("business windows overlap");
    }
    public Instant addHours(Instant since, int hours) {
        if (hours <= 0) throw new IllegalArgumentException("SLA hours must be positive");
        Duration remaining = Duration.ofHours(hours);
        for (LocalDate day = since.atZone(zone).toLocalDate(); ; day = day.plusDays(1)) {
            if (!workingDays.contains(day.getDayOfWeek()) || holidays.contains(day)) continue;
            for (Window window : windows) {
                Instant start = day.atTime(window.start()).atZone(zone).toInstant();
                Instant end = day.atTime(window.end()).atZone(zone).toInstant();
                Instant cursor = since.isAfter(start) ? since : start;
                if (!cursor.isBefore(end)) continue;
                Duration available = Duration.between(cursor, end);
                if (remaining.compareTo(available) <= 0) return cursor.plus(remaining);
                remaining = remaining.minus(available);
            }
        }
    }
}

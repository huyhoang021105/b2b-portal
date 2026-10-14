package com.company.report.alerting.application.port;

import com.company.report.alerting.domain.*;
import java.time.*;
import java.util.List;

public interface J2AlertMetricsReader {
    List<Sample> read(LocalDate from, LocalDate to, Instant now);
    default List<Sample> readCases(Instant now) { return List.of(); }
    record Sample(J2AlertRule rule,String scopeKey,Instant at,Signal signal,String detail) {}
}

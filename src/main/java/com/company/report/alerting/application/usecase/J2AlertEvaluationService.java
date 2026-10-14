package com.company.report.alerting.application.usecase;

import com.company.report.alerting.application.port.*;
import com.company.report.alerting.domain.*;
import java.time.*;
import java.util.*;

/** Same durable evaluator/history as J1; re-reading the lookback replaces corrected observations. */
public class J2AlertEvaluationService {
    private final AlertStore store;
    private final J2AlertMetricsReader reader;
    public J2AlertEvaluationService(AlertStore store,J2AlertMetricsReader reader) { this.store=store;this.reader=reader; }
    public List<Decision> evaluate(LocalDate from,LocalDate to,Instant now) {
        if(to.isBefore(from) || java.time.temporal.ChronoUnit.DAYS.between(from,to)>30)
            throw new IllegalArgumentException("J2 alert replay must contain 1..31 days");
        try { return apply(reader.read(from,to,now)); }
        finally { apply(reader.readCases(now)); } // P1 SLA is checked even if request/telemetry reading fails.
    }
    private List<Decision> apply(List<J2AlertMetricsReader.Sample> samples) {
        return samples.stream().sorted(Comparator.comparing(J2AlertMetricsReader.Sample::at))
            .map(s->store.apply(s.rule().name(),s.scopeKey(),s.rule().runbook(),s.rule().policy(),
                    new Observation(s.at(),s.signal(),s.detail()))).toList();
    }
}

package com.company.report.shared.application;

import com.company.report.shared.application.port.ReportMetaReader;

import java.time.Clock;
import java.time.LocalDate;
import java.util.Objects;

/** {@link ReportMeta} of the rows one job wrote for one day. */
public class ReportMetaService {

    private final ReportMetaReader reader;
    private final Clock clock;

    public ReportMetaService(ReportMetaReader reader, Clock clock) {
        this.reader = Objects.requireNonNull(reader, "reader must not be null");
        this.clock = Objects.requireNonNull(clock, "clock must not be null");
    }

    public ReportMeta meta(String jobName, LocalDate day) {
        return reader.lastBuild(jobName, day)
                .map(b -> new ReportMeta(b.finishedAt(), clock.instant(), b.successfulRuns()))
                .orElseGet(() -> new ReportMeta(null, clock.instant(), 0));
    }
}

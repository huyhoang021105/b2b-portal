package com.company.report.alerting.application.usecase;

import com.company.report.alerting.application.port.JobRunLogReader;
import com.company.report.alerting.domain.FreshnessCheck;
import com.company.report.alerting.domain.FreshnessPolicy;
import com.company.report.alerting.domain.JobFreshness;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Objects;

/** Freshness of the monitored jobs now (GET /_meta/freshness, rules F1–F3). */
public class FreshnessService {

    private final JobRunLogReader reader;
    private final FreshnessPolicy policy;
    private final List<String> jobs;
    private final Clock clock;

    public FreshnessService(JobRunLogReader reader, FreshnessPolicy policy, List<String> jobs, Clock clock) {
        this.reader = Objects.requireNonNull(reader, "reader must not be null");
        this.policy = Objects.requireNonNull(policy, "policy must not be null");
        this.jobs = List.copyOf(jobs);
        this.clock = Objects.requireNonNull(clock, "clock must not be null");
        if (this.jobs.isEmpty()) {
            throw new IllegalArgumentException("at least one job must be monitored");
        }
    }

    public Report check() {
        Instant now = clock.instant();
        return new Report(now, policy, jobs.stream()
                .map(job -> FreshnessCheck.check(policy, reader.summary(job), now))
                .toList());
    }

    public record Report(Instant checkedAt, FreshnessPolicy policy, List<JobFreshness> jobs) {
    }
}

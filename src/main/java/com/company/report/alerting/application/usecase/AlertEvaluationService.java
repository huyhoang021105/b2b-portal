package com.company.report.alerting.application.usecase;

import com.company.report.alerting.application.port.RollupMetricsReader;
import com.company.report.alerting.application.port.RollupMetricsReader.ScopeDay;
import com.company.report.alerting.domain.AlertConditions;
import com.company.report.alerting.domain.AlertRule;
import com.company.report.alerting.domain.Decision;
import com.company.report.alerting.domain.JobFreshness;
import com.company.report.alerting.domain.Signal;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Runs the J1 rules. Data rules D1–D3 judge each built (day, scope), oldest day first, observed at the end of
 * that day; freshness rules F1–F3 judge each monitored job now. Re-running over the same days is harmless:
 * an observation already applied is ALREADY_SEEN.
 */
public class AlertEvaluationService {

    /** Days before {@code from} read for the D1 baseline. */
    public static final int BASELINE_DAYS = 7;

    private final AlertService alerts;
    private final RollupMetricsReader metrics;
    private final FreshnessService freshness;
    private final ZoneId zone;
    private final String rootJob;

    /** @param rootJob the scheduled entry point; only its absence fires F3, its steps would repeat the alert */
    public AlertEvaluationService(AlertService alerts, RollupMetricsReader metrics, FreshnessService freshness,
                                  ZoneId zone, String rootJob) {
        this.alerts = Objects.requireNonNull(alerts, "alerts must not be null");
        this.metrics = Objects.requireNonNull(metrics, "metrics must not be null");
        this.freshness = Objects.requireNonNull(freshness, "freshness must not be null");
        this.zone = Objects.requireNonNull(zone, "zone must not be null");
        this.rootJob = Objects.requireNonNull(rootJob, "rootJob must not be null");
    }

    public Summary evaluateDays(LocalDate from, LocalDate to) {
        Objects.requireNonNull(from, "from must not be null");
        Objects.requireNonNull(to, "to must not be null");
        if (to.isBefore(from)) {
            throw new IllegalArgumentException("to (" + to + ") is before from (" + from + ")");
        }
        Map<String, Map<LocalDate, ScopeDay>> byScope = new LinkedHashMap<>();
        for (ScopeDay row : metrics.read(from.minusDays(BASELINE_DAYS), to)) {
            byScope.computeIfAbsent(row.scopePath(), s -> new LinkedHashMap<>()).put(row.day(), row);
        }
        Tally tally = new Tally();
        for (LocalDate day = from; !day.isAfter(to); day = day.plusDays(1)) {
            Instant at = day.plusDays(1).atStartOfDay(zone).toInstant();
            for (Map.Entry<String, Map<LocalDate, ScopeDay>> scope : byScope.entrySet()) {
                ScopeDay row = scope.getValue().get(day);
                if (row != null) {   // a day not built is the freshness rules' business
                    evaluateDay(scope.getKey(), scope.getValue(), row, at, tally);
                }
            }
        }
        return tally.summary();
    }

    public Summary evaluateFreshness() {
        FreshnessService.Report report = freshness.check();
        Tally tally = new Tally();
        for (JobFreshness job : report.jobs()) {
            String detail = "status=" + job.status() + " last_success=" + job.lastSuccessDate();
            tally.add(alerts.record(AlertRule.F1_DATA_LATE, job.jobName(), report.checkedAt(), job.late(), detail));
            tally.add(alerts.record(AlertRule.F2_JOB_FAILING, job.jobName(), report.checkedAt(), job.failing(),
                    "consecutive_failures=" + job.consecutiveFailures()));
            if (job.jobName().equals(rootJob)) {
                tally.add(alerts.record(AlertRule.F3_JOB_NOT_RUN, job.jobName(), report.checkedAt(), job.notRun(),
                        detail));
            }
        }
        return tally.summary();
    }

    private void evaluateDay(String scope, Map<LocalDate, ScopeDay> history, ScopeDay row, Instant at, Tally tally) {
        List<Integer> previous = new ArrayList<>();
        for (int back = BASELINE_DAYS; back >= 1; back--) {
            ScopeDay before = history.get(row.day().minusDays(back));
            previous.add(before == null ? null : before.unassignedOver7d());
        }
        ScopeDay dayBefore = history.get(row.day().minusDays(1));
        int vehiclesBefore = dayBefore == null ? row.totalVehicles() : dayBefore.totalVehicles();

        Signal d1 = AlertConditions.unassignedSpike(row.unassignedOver7d(), previous, row.totalVehicles());
        Signal d2 = AlertConditions.removedSpike(row.removed1d(), vehiclesBefore);
        Signal d3 = AlertConditions.totalsMatch(row.totalVehicles(), row.telemetryTotal(), row.telemetryBuilt());
        tally.add(alerts.record(AlertRule.D1_UNASSIGNED_SPIKE, scope, at, d1,
                "unassigned_over_7d=" + row.unassignedOver7d() + " day=" + row.day()));
        tally.add(alerts.record(AlertRule.D2_REMOVED_SPIKE, scope, at, d2,
                "removed_1d=" + row.removed1d() + " of " + vehiclesBefore + " day=" + row.day()));
        tally.add(alerts.record(AlertRule.D3_FLEET_TELEMETRY_MISMATCH, scope, at, d3,
                "fleet=" + row.totalVehicles() + " telemetry=" + row.telemetryTotal() + " day=" + row.day()));
    }

    /** @param evaluated observations applied (ALREADY_SEEN not counted) */
    public record Summary(int evaluated, int fired, int resolved) {
    }

    private static final class Tally {
        private int evaluated;
        private int fired;
        private int resolved;

        void add(Decision decision) {
            switch (decision.action()) {
                case ALREADY_SEEN -> {
                    return;
                }
                case FIRE -> fired++;
                case RESOLVE -> resolved++;
                default -> {
                    // NONE, STILL_OPEN
                }
            }
            evaluated++;
        }

        Summary summary() {
            return new Summary(evaluated, fired, resolved);
        }
    }
}

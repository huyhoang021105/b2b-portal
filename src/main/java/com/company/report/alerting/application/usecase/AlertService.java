package com.company.report.alerting.application.usecase;

import com.company.report.alerting.application.port.AlertStore;
import com.company.report.alerting.domain.AlertRule;
import com.company.report.alerting.domain.Decision;
import com.company.report.alerting.domain.Observation;
import com.company.report.alerting.domain.Signal;

import java.time.Instant;
import java.util.List;
import java.util.Objects;

/** Records one observation of a rule for a scope: evaluates it and opens, keeps or closes the alert. */
public class AlertService {

    private final AlertStore store;

    public AlertService(AlertStore store) {
        this.store = Objects.requireNonNull(store, "store must not be null");
    }

    /**
     * @param scopeKey scope path for data rules, job name for freshness rules
     * @param at       time of the observation (data day or check time); an older one with the same signal changes
     *                 nothing, with another signal it is a correction and the history is judged again
     * @param detail   short human-readable value shown with the alert, no personal data
     */
    public Decision record(AlertRule rule, String scopeKey, Instant at, Signal signal, String detail) {
        Objects.requireNonNull(rule, "rule must not be null");
        Objects.requireNonNull(scopeKey, "scopeKey must not be null");
        Objects.requireNonNull(at, "at must not be null");
        Objects.requireNonNull(signal, "signal must not be null");
        return store.apply(rule.name(), scopeKey, rule.runbook(), rule.policy(), new Observation(at, signal, detail));
    }

    public List<AlertStore.OpenAlert> openAlerts() {
        return store.findOpen();
    }
}

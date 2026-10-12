package com.company.report.telemetry.adapter.out;

import com.company.report.telemetry.application.port.TelemetryRepositoryPort;
import com.company.report.telemetry.domain.TelemetryDailyRollup;
import com.company.report.access.domain.ScopeFilter;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;

public class InMemoryTelemetryRepositoryAdapter implements TelemetryRepositoryPort {

    private final List<TelemetryDailyRollup> store = new CopyOnWriteArrayList<>();

    public InMemoryTelemetryRepositoryAdapter() {}

    public InMemoryTelemetryRepositoryAdapter(List<TelemetryDailyRollup> seed) {
        if (seed != null) {
            this.store.addAll(seed);
        }
    }

    @Override
    public List<TelemetryDailyRollup> findByDate(LocalDate date, ScopeFilter filter) {
        // Smoke fallback has no vehicle/revision snapshots to rebuild SELF_ONLY metrics; fail closed.
        if (!filter.includeDescendants()) return List.of();
        return findByDate(date).stream().filter(r -> filter.covers(r.getScopePath())).toList();
    }

    @Override
    public List<TelemetryDailyRollup> findByDate(LocalDate date) {
        return store.stream()
                .filter(r -> r.getRollupDate().equals(date))
                .toList();
    }

    @Override
    public Optional<TelemetryDailyRollup> findByDateAndScopePath(LocalDate date, String scopePath) {
        return store.stream()
                .filter(r -> r.getRollupDate().equals(date) && r.getScopePath().toString().equals(scopePath))
                .findFirst();
    }

    @Override
    public void save(TelemetryDailyRollup rollup) {
        store.removeIf(r -> r.getId().equals(rollup.getId()));
        store.add(rollup);
    }

    @Override
    public int executeRollup(LocalDate snapshotDate, java.util.UUID jobRunId) {
        return (int) store.stream().filter(r -> r.getRollupDate().equals(snapshotDate)).count();
    }
}

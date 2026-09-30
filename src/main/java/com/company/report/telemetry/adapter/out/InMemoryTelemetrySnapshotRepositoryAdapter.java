package com.company.report.telemetry.adapter.out;

import com.company.report.telemetry.application.port.TelemetrySnapshotRepositoryPort;
import com.company.report.telemetry.domain.TelemetryDailySnapshot;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

public class InMemoryTelemetrySnapshotRepositoryAdapter implements TelemetrySnapshotRepositoryPort {

    private final List<TelemetryDailySnapshot> store = new CopyOnWriteArrayList<>();

    public InMemoryTelemetrySnapshotRepositoryAdapter() {}

    public InMemoryTelemetrySnapshotRepositoryAdapter(List<TelemetryDailySnapshot> seed) {
        if (seed != null) {
            this.store.addAll(seed);
        }
    }

    @Override
    public int executeSnapshot(LocalDate snapshotDate, UUID jobRunId) {
        return (int) store.stream().filter(s -> s.snapshotDate().equals(snapshotDate)).count();
    }

    @Override
    public List<TelemetryDailySnapshot> findByDate(LocalDate snapshotDate) {
        return store.stream()
                .filter(s -> s.snapshotDate().equals(snapshotDate))
                .toList();
    }

    public void save(TelemetryDailySnapshot snapshot) {
        store.removeIf(s -> s.snapshotDate().equals(snapshot.snapshotDate())
                && s.vehicleId() == snapshot.vehicleId()
                && s.revision() == snapshot.revision());
        store.add(snapshot);
    }
}

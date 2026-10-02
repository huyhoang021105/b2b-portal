package com.company.report.fleet.application.port;

import com.company.report.fleet.domain.VehicleDailySnapshot;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public interface VehicleSnapshotRepositoryPort {

    /** All snapshot rows of {@code day}; empty if the day has no row. */
    List<VehicleDailySnapshot> findByDate(LocalDate day);

    /**
     * Replaces every row of {@code day} with {@code rows} in one transaction (decision 008, Phase 3):
     * a vehicle that dropped out on a re-run does not stay behind, and a failed write keeps the old day.
     */
    void replaceDay(LocalDate day, List<VehicleDailySnapshot> rows, UUID jobRunId);
}

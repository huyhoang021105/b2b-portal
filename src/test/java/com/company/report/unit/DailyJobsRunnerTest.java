package com.company.report.unit;

import com.company.report.bootstrap.DailyJobsRunner;
import com.company.report.fleet.application.port.BuildFleetDailyRollupUseCase;
import com.company.report.fleet.application.port.BuildVehicleDailySnapshotUseCase;
import com.company.report.identityreport.application.port.BuildOrgDailySnapshotUseCase;
import com.company.report.identityreport.application.port.BuildUserDailySnapshotUseCase;
import com.company.report.identityreport.application.port.DimTenantRefreshUseCase;
import com.company.report.telemetry.application.port.BuildTelemetryDailyRollupUseCase;
import com.company.report.telemetry.application.port.BuildTelemetryDailySnapshotUseCase;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

class DailyJobsRunnerTest {

    private static final LocalDate FROM = LocalDate.of(2026, 9, 1);
    private static final LocalDate TO = LocalDate.of(2026, 9, 2);

    private final DimTenantRefreshUseCase dim = mock(DimTenantRefreshUseCase.class);
    private final BuildVehicleDailySnapshotUseCase vehicle = mock(BuildVehicleDailySnapshotUseCase.class);
    private final BuildFleetDailyRollupUseCase rollup = mock(BuildFleetDailyRollupUseCase.class);
    private final BuildTelemetryDailySnapshotUseCase telemetrySnapshot = mock(BuildTelemetryDailySnapshotUseCase.class);
    private final BuildTelemetryDailyRollupUseCase telemetryRollup = mock(BuildTelemetryDailyRollupUseCase.class);
    private final BuildOrgDailySnapshotUseCase org = mock(BuildOrgDailySnapshotUseCase.class);
    private final BuildUserDailySnapshotUseCase user = mock(BuildUserDailySnapshotUseCase.class);
    private final DailyJobsRunner.Jobs jobs = new DailyJobsRunner.Jobs(
            dim, vehicle, rollup, telemetrySnapshot, telemetryRollup, org, user);

    @Test
    @DisplayName("refreshes dim_tenant once, then each day in the order of decision 006 section 5.2")
    void runsDaysInOrder() {
        new DailyJobsRunner(FROM, TO, jobs).run(null);

        InOrder order = inOrder(dim, vehicle, rollup, telemetrySnapshot, telemetryRollup, org, user);
        order.verify(dim).refresh(TO);
        for (LocalDate day : new LocalDate[]{FROM, TO}) {
            order.verify(vehicle).build(day);
            order.verify(rollup).build(day);
            order.verify(telemetrySnapshot).buildSnapshot(day, null);
            order.verify(telemetryRollup).buildRollup(day, null);
            order.verify(org).build(day);
            order.verify(user).build(day);
        }
        verify(dim, times(1)).refresh(any());
    }

    @Test
    @DisplayName("a range that ends before it starts is rejected before any job runs")
    void rejectsReversedRange() {
        assertThrows(IllegalArgumentException.class, () -> new DailyJobsRunner(TO, FROM, jobs));
    }
}

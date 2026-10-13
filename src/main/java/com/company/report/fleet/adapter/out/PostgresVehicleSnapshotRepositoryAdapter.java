package com.company.report.fleet.adapter.out;

import com.company.report.fleet.application.port.VehicleSnapshotRepositoryPort;
import com.company.report.fleet.domain.VehicleDailySnapshot;
import com.company.report.fleet.domain.VehicleState;
import com.company.report.fleet.domain.VehicleStatus;
import com.company.report.shared.adapter.out.PostgresDatasetRevisionWriter;
import com.company.report.shared.application.JobNames;
import com.company.report.shared.application.port.DatasetRevisionWriter;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Types;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * rpt.vehicle_daily_snapshot. A day is replaced as a whole (DELETE + batched INSERT) in one
 * transaction: a re-run leaves no stale vehicle behind, and a failed write keeps the old day.
 */
public class PostgresVehicleSnapshotRepositoryAdapter implements VehicleSnapshotRepositoryPort {

    private static final int BATCH_SIZE = 1_000;

    private static final String SELECT_SQL = """
            SELECT snapshot_date, vehicle_id, country_code, organization_id, owning_tenant_id,
                   CAST(owning_tenant_path AS text) AS owning_tenant_path, CAST(branch_path AS text) AS branch_path,
                   vin, license_plate, model_code, org_display_name, status, status_reason, lock_state,
                   sync_status, driver_id, driver_display, unassigned_days, is_new, status_changed
            FROM rpt.vehicle_daily_snapshot
            WHERE snapshot_date = ?
            ORDER BY vehicle_id
            """;

    private static final String DELETE_SQL = "DELETE FROM rpt.vehicle_daily_snapshot WHERE snapshot_date = ?";

    private static final String INSERT_SQL = """
            INSERT INTO rpt.vehicle_daily_snapshot (
                snapshot_date, vehicle_id, country_code, organization_id, owning_tenant_id,
                owning_tenant_path, branch_path, vin, license_plate, model_code, org_display_name,
                status, status_reason, lock_state, sync_status, has_active_driver, driver_id, driver_display,
                unassigned_days, is_new, status_changed, job_run_id)
            VALUES (?, ?, ?, ?, ?, CAST(? AS ltree), CAST(? AS ltree), ?, ?, ?, ?,
                    ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            """;

    private static final RowMapper<VehicleDailySnapshot> MAPPER = (rs, rowNum) -> new VehicleDailySnapshot(
            rs.getObject("snapshot_date", LocalDate.class),
            new VehicleState(
                    rs.getLong("vehicle_id"),
                    rs.getString("country_code"),
                    rs.getObject("organization_id", Long.class),
                    rs.getLong("owning_tenant_id"),
                    rs.getString("owning_tenant_path"),
                    rs.getString("branch_path"),
                    rs.getString("vin"),
                    rs.getString("license_plate"),
                    rs.getString("model_code"),
                    rs.getString("org_display_name"),
                    VehicleStatus.valueOf(rs.getString("status")),
                    rs.getString("status_reason"),
                    rs.getString("lock_state"),
                    rs.getString("sync_status"),
                    rs.getObject("driver_id", Long.class),
                    rs.getString("driver_display")),
            rs.getInt("unassigned_days"),
            rs.getBoolean("is_new"),
            rs.getBoolean("status_changed"));

    private final JdbcTemplate jdbc;
    private final TransactionTemplate transaction;
    private final DatasetRevisionWriter revisions;

    public PostgresVehicleSnapshotRepositoryAdapter(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
        this.transaction = new TransactionTemplate(new DataSourceTransactionManager(
                Objects.requireNonNull(jdbc.getDataSource(), "JdbcTemplate has no DataSource")));
        this.revisions = new PostgresDatasetRevisionWriter(jdbc);
    }

    @Override
    public List<VehicleDailySnapshot> findByDate(LocalDate day) {
        return jdbc.query(SELECT_SQL, MAPPER, Objects.requireNonNull(day, "day"));
    }

    @Override
    public void replaceDay(LocalDate day, List<VehicleDailySnapshot> rows, UUID jobRunId) {
        Objects.requireNonNull(day, "day");
        Objects.requireNonNull(rows, "rows");
        for (VehicleDailySnapshot row : rows) {
            if (!row.snapshotDate().equals(day)) {
                throw new IllegalArgumentException("row of vehicle " + row.vehicleId() + " is dated "
                        + row.snapshotDate() + ", expected " + day);
            }
        }
        transaction.executeWithoutResult(status -> {
            jdbc.update(DELETE_SQL, day);
            jdbc.batchUpdate(INSERT_SQL, rows, BATCH_SIZE, (ps, row) -> bind(ps, row, jobRunId));
            revisions.bump(JobNames.FLEET_VEHICLE_SNAPSHOT, day);   // commits with the rows, or not at all
        });
    }

    // Explicit SQL types, so NULLs are sent with the column's type.
    private static void bind(PreparedStatement ps, VehicleDailySnapshot row, UUID jobRunId) throws SQLException {
        VehicleState s = row.state();
        ps.setObject(1, row.snapshotDate(), Types.DATE);
        ps.setLong(2, s.vehicleId());
        ps.setString(3, s.countryCode());
        ps.setObject(4, s.organizationId(), Types.BIGINT);
        ps.setLong(5, s.owningTenantId());
        ps.setString(6, s.owningTenantPath());
        ps.setObject(7, s.branchPath(), Types.VARCHAR);
        ps.setString(8, s.vin());
        ps.setObject(9, s.licensePlate(), Types.VARCHAR);
        ps.setObject(10, s.modelCode(), Types.VARCHAR);
        ps.setObject(11, s.orgDisplayName(), Types.VARCHAR);
        ps.setString(12, s.status().name());
        ps.setObject(13, s.statusReason(), Types.VARCHAR);
        ps.setObject(14, s.lockState(), Types.VARCHAR);
        ps.setObject(15, s.syncStatus(), Types.VARCHAR);
        ps.setBoolean(16, row.hasActiveDriver());
        ps.setObject(17, s.driverId(), Types.BIGINT);
        ps.setObject(18, s.driverDisplay(), Types.VARCHAR);
        ps.setInt(19, row.unassignedDays());
        ps.setBoolean(20, row.isNew());
        ps.setBoolean(21, row.statusChanged());
        ps.setObject(22, jobRunId, Types.OTHER);
    }
}

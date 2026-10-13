package com.company.report.fleet.adapter.out;

import com.company.report.fleet.application.port.FleetDailyRollupWriterPort;
import com.company.report.fleet.application.usecase.BuildVehicleDailySnapshotService;
import com.company.report.shared.adapter.out.PostgresDatasetRevisionWriter;
import com.company.report.shared.application.JobNames;
import com.company.report.shared.application.port.DatasetRevisionWriter;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDate;
import java.util.Objects;
import java.util.UUID;

/**
 * Writes rpt.fleet_daily_rollup for one day with a single INSERT ... SELECT over
 * rpt.vehicle_daily_snapshot (decision 006 section 4) plus the driver columns (decision 008 D6).
 * The day is replaced as a whole (DELETE + INSERT) in one transaction, like the snapshot job.
 */
public class PostgresFleetDailyRollupWriterAdapter implements FleetDailyRollupWriterPort {

    private static final String DELETE_SQL = "DELETE FROM rpt.fleet_daily_rollup WHERE snapshot_date = :snapshotDate";

    private static final String INSERT_SQL = """
            INSERT INTO rpt.fleet_daily_rollup (
                snapshot_date, scope_path, total_vehicles, operational_count, maintenance_count, retired_count,
                assigned_count, unassigned_count, unassigned_over_7d, added_1d, removed_1d, added_7d, removed_7d,
                total_drivers, drivers_active, drivers_unassigned, job_run_id)
            -- The date is written as CAST(:snapshotDate AS date) everywhere, not read from a
            -- params CTE: a CTE value is unknown at plan time, so "snapshot_date = p.d" became a
            -- join filter and the (date, path) index could not be used (docs/explain-w2-j1.md).
            WITH
            -- Every tenant node gets a row, even with 0 vehicles.
            scopes AS (
                SELECT tenant_path AS scope_path
                FROM rpt.dim_tenant
            ),
            current_day AS (
                SELECT s.scope_path,
                       count(v.vehicle_id)                                               AS total_vehicles,
                       count(*) FILTER (WHERE v.status = 'OPERATIONAL')                  AS operational_count,
                       count(*) FILTER (WHERE v.status = 'MAINTENANCE')                  AS maintenance_count,
                       count(*) FILTER (WHERE v.status = 'RETIRED')                      AS retired_count,
                       count(*) FILTER (WHERE v.has_active_driver)                       AS assigned_count,
                       count(*) FILTER (WHERE NOT v.has_active_driver)                   AS unassigned_count,
                       count(*) FILTER (WHERE NOT v.has_active_driver
                                          AND v.unassigned_days > 7)                     AS unassigned_over_7d
                FROM scopes s
                LEFT JOIN rpt.vehicle_daily_snapshot v
                       ON v.snapshot_date = CAST(:snapshotDate AS date)
                      AND v.owning_tenant_path <@ s.scope_path
                GROUP BY s.scope_path
            ),
            -- Membership of each vehicle in each scope on D, D-1 and D-7, using the path
            -- of THAT day: a vehicle moved to another branch is removed there, added here.
            presence AS (
                SELECT s.scope_path,
                       v.vehicle_id,
                       bool_or(v.snapshot_date = CAST(:snapshotDate AS date))     AS in_d,
                       bool_or(v.snapshot_date = CAST(:snapshotDate AS date) - 1) AS in_d1,
                       bool_or(v.snapshot_date = CAST(:snapshotDate AS date) - 7) AS in_d7
                FROM scopes s
                JOIN rpt.vehicle_daily_snapshot v
                  ON v.snapshot_date IN (CAST(:snapshotDate AS date),
                                         CAST(:snapshotDate AS date) - 1,
                                         CAST(:snapshotDate AS date) - 7)
                 AND v.owning_tenant_path <@ s.scope_path
                GROUP BY s.scope_path, v.vehicle_id
            ),
            diff AS (
                SELECT scope_path,
                       count(*) FILTER (WHERE in_d AND NOT in_d1) AS added_1d,
                       count(*) FILTER (WHERE in_d1 AND NOT in_d) AS removed_1d,
                       count(*) FILTER (WHERE in_d AND NOT in_d7) AS added_7d,
                       count(*) FILTER (WHERE in_d7 AND NOT in_d) AS removed_7d
                FROM presence
                GROUP BY scope_path
            ),
            -- A baseline day counts only if its snapshot job succeeded (decision 006 section 6).
            baseline AS (
                SELECT EXISTS (SELECT 1 FROM ops.job_run_log j
                               WHERE j.job_name = :snapshotJob AND j.status = 'SUCCESS'
                                 AND j.target_date = CAST(:snapshotDate AS date) - 1) AS has_d1,
                       EXISTS (SELECT 1 FROM ops.job_run_log j
                               WHERE j.job_name = :snapshotJob AND j.status = 'SUCCESS'
                                 AND j.target_date = CAST(:snapshotDate AS date) - 7) AS has_d7
            ),
            -- Drivers (decision 008 D6): effective at the end of D, i.e. at (D+1) 00:00 +07.
            driving AS (
                SELECT DISTINCT driver_id
                FROM rpt.vehicle_daily_snapshot
                WHERE snapshot_date = CAST(:snapshotDate AS date) AND driver_id IS NOT NULL
            ),
            drivers AS (
                SELECT s.scope_path,
                       count(d.id)                                                        AS total_drivers,
                       count(*) FILTER (WHERE d.status = 'ACTIVE')                        AS drivers_active,
                       -- Not the driver of any vehicle on D, whatever scope that vehicle is in.
                       count(*) FILTER (WHERE d.id IS NOT NULL AND dr.driver_id IS NULL)  AS drivers_unassigned
                FROM scopes s
                LEFT JOIN biz.driver d
                       ON COALESCE(d.branch_path, d.owning_tenant_path) <@ s.scope_path
                      AND d.effective_from < CAST(CAST(:snapshotDate AS date) + 1 AS timestamp) AT TIME ZONE 'Asia/Ho_Chi_Minh'
                      AND (d.effective_until IS NULL
                           OR d.effective_until >= CAST(CAST(:snapshotDate AS date) + 1 AS timestamp) AT TIME ZONE 'Asia/Ho_Chi_Minh')
                LEFT JOIN driving dr ON dr.driver_id = d.id
                GROUP BY s.scope_path
            )
            SELECT CAST(:snapshotDate AS date), c.scope_path,
                   c.total_vehicles, c.operational_count, c.maintenance_count, c.retired_count,
                   c.assigned_count, c.unassigned_count, c.unassigned_over_7d,
                   CASE WHEN b.has_d1 THEN COALESCE(d.added_1d, 0)   END,
                   CASE WHEN b.has_d1 THEN COALESCE(d.removed_1d, 0) END,
                   CASE WHEN b.has_d7 THEN COALESCE(d.added_7d, 0)   END,
                   CASE WHEN b.has_d7 THEN COALESCE(d.removed_7d, 0) END,
                   dv.total_drivers, dv.drivers_active, dv.drivers_unassigned,
                   CAST(:jobRunId AS uuid)
            FROM current_day c
            CROSS JOIN baseline b
            LEFT JOIN diff d ON d.scope_path = c.scope_path
            JOIN drivers dv ON dv.scope_path = c.scope_path
            """;

    private final NamedParameterJdbcTemplate jdbc;
    private final TransactionTemplate transaction;
    private final DatasetRevisionWriter revisions;

    public PostgresFleetDailyRollupWriterAdapter(JdbcTemplate jdbcTemplate) {
        this.jdbc = new NamedParameterJdbcTemplate(jdbcTemplate);
        this.transaction = new TransactionTemplate(new DataSourceTransactionManager(
                Objects.requireNonNull(jdbcTemplate.getDataSource(), "JdbcTemplate has no DataSource")));
        this.revisions = new PostgresDatasetRevisionWriter(jdbcTemplate);
    }

    @Override
    public int replaceDay(LocalDate day, UUID jobRunId) {
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("snapshotDate", Objects.requireNonNull(day, "day"))
                .addValue("jobRunId", Objects.requireNonNull(jobRunId, "jobRunId").toString())
                .addValue("snapshotJob", BuildVehicleDailySnapshotService.JOB_NAME);
        Integer rows = transaction.execute(status -> {
            jdbc.update(DELETE_SQL, params);
            int written = jdbc.update(INSERT_SQL, params);
            revisions.bump(JobNames.FLEET_DAILY_ROLLUP, day);   // commits with the rows, or not at all
            return written;
        });
        return rows == null ? 0 : rows;
    }
}

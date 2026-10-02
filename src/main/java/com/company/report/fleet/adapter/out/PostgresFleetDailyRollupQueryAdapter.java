package com.company.report.fleet.adapter.out;

import com.company.report.fleet.application.port.FleetDailyRollupQueryPort;
import com.company.report.fleet.application.usecase.BuildVehicleDailySnapshotService;
import com.company.report.fleet.domain.FleetDailyRollup;
import com.company.report.shared.ScopePath;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

import java.time.LocalDate;
import java.util.List;

/**
 * Computes the fleet rollup of one day from {@code rpt.vehicle_daily_snapshot}.
 * Native SQL, bound parameters only (no string concatenation), mapped to a projection.
 */
public class PostgresFleetDailyRollupQueryAdapter implements FleetDailyRollupQueryPort {

    static final String SNAPSHOT_JOB = BuildVehicleDailySnapshotService.JOB_NAME;

    private static final String SQL = """
            -- The date is written as CAST(:snapshotDate AS date) everywhere, not read from a
            -- params CTE: a CTE value is unknown at plan time, so "snapshot_date = p.d" became a
            -- join filter and the (date, path) index could not be used (docs/explain-w2-j1.md).
            WITH
            -- Every tenant node under the requested scope gets a row, even with 0 vehicles.
            scopes AS (
                SELECT tenant_path AS scope_path
                FROM rpt.dim_tenant
                WHERE tenant_path <@ CAST(:scopePath AS ltree)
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
            )
            SELECT c.scope_path::text AS scope_path,
                   c.total_vehicles, c.operational_count, c.maintenance_count, c.retired_count,
                   c.assigned_count, c.unassigned_count, c.unassigned_over_7d,
                   -- count() is bigint; integer like the rpt table, and so JDBC can read it as Integer (nullable)
                   CAST(CASE WHEN b.has_d1 THEN COALESCE(d.added_1d, 0)   END AS integer) AS added_1d,
                   CAST(CASE WHEN b.has_d1 THEN COALESCE(d.removed_1d, 0) END AS integer) AS removed_1d,
                   CAST(CASE WHEN b.has_d7 THEN COALESCE(d.added_7d, 0)   END AS integer) AS added_7d,
                   CAST(CASE WHEN b.has_d7 THEN COALESCE(d.removed_7d, 0) END AS integer) AS removed_7d
            FROM current_day c
            CROSS JOIN baseline b
            LEFT JOIN diff d ON d.scope_path = c.scope_path
            ORDER BY c.scope_path
            """;

    private final NamedParameterJdbcTemplate jdbc;

    public PostgresFleetDailyRollupQueryAdapter(JdbcTemplate jdbcTemplate) {
        this.jdbc = new NamedParameterJdbcTemplate(jdbcTemplate);
    }

    @Override
    public List<FleetDailyRollup> computeForDate(LocalDate snapshotDate, ScopePath scope) {
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("snapshotDate", snapshotDate)
                .addValue("scopePath", scope.toString())
                .addValue("snapshotJob", SNAPSHOT_JOB);
        RowMapper<FleetDailyRollup> mapper = (rs, rowNum) -> new FleetDailyRollup(
                snapshotDate,
                ScopePath.parse(rs.getString("scope_path")),
                rs.getInt("total_vehicles"),
                rs.getInt("operational_count"),
                rs.getInt("maintenance_count"),
                rs.getInt("retired_count"),
                rs.getInt("assigned_count"),
                rs.getInt("unassigned_count"),
                rs.getInt("unassigned_over_7d"),
                rs.getObject("added_1d", Integer.class),
                rs.getObject("removed_1d", Integer.class),
                rs.getObject("added_7d", Integer.class),
                rs.getObject("removed_7d", Integer.class));
        return jdbc.query(SQL, params, mapper);
    }
}

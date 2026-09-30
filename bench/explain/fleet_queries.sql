-- EXPLAIN (ANALYZE, BUFFERS) for the two fleet read paths. Run by run_fleet_explain.sh.
-- fleet_rollup is the SQL of PostgresFleetDailyRollupQueryAdapter, copied with $1/$2 for the
-- named parameters. Keep the two in sync when the adapter SQL changes.

SET max_parallel_workers_per_gather = 0;   -- see fleet_seed_volume.sql

PREPARE fleet_rollup(date, text) AS
-- The date is written as CAST($1 AS date) everywhere, not read from a
-- params CTE: a CTE value is unknown at plan time, so "snapshot_date = p.d" became a
-- join filter and the (date, path) index could not be used (docs/explain-w2-j1.md).
WITH
-- Every tenant node under the requested scope gets a row, even with 0 vehicles.
scopes AS (
    SELECT tenant_path AS scope_path
    FROM rpt.dim_tenant
    WHERE tenant_path <@ CAST($2 AS ltree)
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
           ON v.snapshot_date = CAST($1 AS date)
          AND v.owning_tenant_path <@ s.scope_path
    GROUP BY s.scope_path
),
-- Membership of each vehicle in each scope on D, D-1 and D-7, using the path
-- of THAT day: a vehicle moved to another branch is removed there, added here.
presence AS (
    SELECT s.scope_path,
           v.vehicle_id,
           bool_or(v.snapshot_date = CAST($1 AS date))     AS in_d,
           bool_or(v.snapshot_date = CAST($1 AS date) - 1) AS in_d1,
           bool_or(v.snapshot_date = CAST($1 AS date) - 7) AS in_d7
    FROM scopes s
    JOIN rpt.vehicle_daily_snapshot v
      ON v.snapshot_date IN (CAST($1 AS date),
                             CAST($1 AS date) - 1,
                             CAST($1 AS date) - 7)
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
                   WHERE j.job_name = 'fleet_vehicle_snapshot' AND j.status = 'SUCCESS'
                     AND j.target_date = CAST($1 AS date) - 1) AS has_d1,
           EXISTS (SELECT 1 FROM ops.job_run_log j
                   WHERE j.job_name = 'fleet_vehicle_snapshot' AND j.status = 'SUCCESS'
                     AND j.target_date = CAST($1 AS date) - 7) AS has_d7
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
ORDER BY c.scope_path;

PREPARE fleet_trend(text, date, date) AS
SELECT snapshot_date, total_vehicles, added_1d, removed_1d
FROM rpt.fleet_daily_rollup
WHERE scope_path = CAST($1 AS ltree)
  AND snapshot_date BETWEEN $2 AND $3
ORDER BY snapshot_date;

\echo '### rollup_wide    (scope vn: 221 nodes, whole fleet)'
EXPLAIN (ANALYZE, BUFFERS) EXECUTE fleet_rollup('2026-09-22', 'vn');
\echo '### rollup_branch  (scope vn.org_07.branch_03: 1 node)'
EXPLAIN (ANALYZE, BUFFERS) EXECUTE fleet_rollup('2026-09-22', 'vn.org_07.branch_03');
\echo '### trend_90d      (scope vn.org_07, 90 days)'
EXPLAIN (ANALYZE, BUFFERS) EXECUTE fleet_trend('vn.org_07', '2026-06-25', '2026-09-22');

-- V23__rpt_mv_fleet_trend.sql
-- fleet-trend read model (benchmark config C): the rollup columns ordered by (scope_path, snapshot_date), the
-- order the trend query reads. Same grain, columns and NULLs as rpt.fleet_daily_rollup; no new computation.
-- Refreshed after each committed fleet_daily_rollup run (job mv_fleet_trend_refresh in ops.job_run_log).
-- The API reads it only when the last refresh started after the last rollup run ended, else the table.
CREATE MATERIALIZED VIEW rpt.mv_fleet_trend AS
SELECT snapshot_date, scope_path,
       total_vehicles, operational_count, maintenance_count, retired_count,
       assigned_count, unassigned_count, unassigned_over_7d,
       added_1d, removed_1d, added_7d, removed_7d,
       total_drivers, drivers_active, drivers_unassigned
FROM rpt.fleet_daily_rollup
ORDER BY scope_path, snapshot_date
WITH DATA;

-- Unique: required by REFRESH ... CONCURRENTLY (readers are not blocked while it refreshes).
CREATE UNIQUE INDEX ux_mv_fleet_trend_scope_date ON rpt.mv_fleet_trend (scope_path, snapshot_date);

COMMENT ON MATERIALIZED VIEW rpt.mv_fleet_trend IS
    'Copy of rpt.fleet_daily_rollup for GET /reports/fleet-trend; fresh only after mv_fleet_trend_refresh';

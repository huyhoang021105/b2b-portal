-- V11__rpt_fleet_rollup_indexes.sql
-- Two indexes for the two fleet read paths. Measurements before/after: docs/explain-w2-j1.md

-- btree_gist lets a GiST index carry a plain column (date) next to the ltree one.
CREATE EXTENSION IF NOT EXISTS btree_gist;

-- 1. Daily rollup (PostgresFleetDailyRollupQueryAdapter): for each scope node it looks up
--    "snapshot_date = D AND owning_tenant_path <@ scope". The PK (snapshot_date, vehicle_id)
--    only narrows the date, the V7 GiST only the path; this one answers both at once.
CREATE INDEX IF NOT EXISTS idx_vehicle_daily_snapshot_date_path_gist
    ON rpt.vehicle_daily_snapshot USING gist (snapshot_date, owning_tenant_path);

-- 2. Trend of one scope over a date range: "scope_path = X AND snapshot_date BETWEEN a AND b".
--    The PK (snapshot_date, scope_path) has the columns in the wrong order for it: the range
--    column first means scanning every scope of every day in the range. Equality column first.
CREATE INDEX IF NOT EXISTS idx_fleet_daily_rollup_scope_date
    ON rpt.fleet_daily_rollup (scope_path, snapshot_date);

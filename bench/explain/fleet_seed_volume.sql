-- Synthetic volume for EXPLAIN only (never run on the dev/real DB): psql -v vehicles=100000 -v days=30
-- Tenant tree: vn -> 20 org regions -> 10 branches each = 221 nodes. Last snapshot day: 2026-09-22.
\set ON_ERROR_STOP on
-- The compose Postgres has Docker's default 64 MB /dev/shm: parallel workers (query and
-- VACUUM) allocate shared memory there and fail on millions of rows. Single-process only,
-- which also keeps the before/after plans comparable.
SET max_parallel_workers_per_gather = 0;
SET max_parallel_maintenance_workers = 0;
\set end_date '''2026-09-22'''

INSERT INTO identity.biz_type (id, tier, display_name)
VALUES ('HQ', 'SYSTEM', 'HQ'), ('FLEET', 'BUSINESS', 'Fleet') ON CONFLICT DO NOTHING;

INSERT INTO identity.organization (id, country_code, slug, display_name)
SELECT 100 + o, 'vn', 'org-' || lpad(o::text, 2, '0'), 'Org ' || o
FROM generate_series(1, 20) o;

INSERT INTO identity.tenant (id, country_code, tenant_path, parent_tenant_id, biz_type_id, org_unit_type, display_name, organization_id)
SELECT 1, 'vn', 'vn', NULL, 'HQ', NULL, 'Viet Nam', NULL
UNION ALL
SELECT 1000 + o, 'vn', ('vn.org_' || lpad(o::text, 2, '0'))::ltree, 1, 'FLEET', 'REGION', 'Org ' || o, 100 + o
FROM generate_series(1, 20) o;

INSERT INTO identity.tenant (id, country_code, tenant_path, parent_tenant_id, biz_type_id, org_unit_type, display_name, organization_id)
SELECT 10000 + o * 100 + b, 'vn',
       ('vn.org_' || lpad(o::text, 2, '0') || '.branch_' || lpad(b::text, 2, '0'))::ltree,
       1000 + o, 'FLEET', 'BRANCH', 'Branch ' || o || '-' || b, 100 + o
FROM generate_series(1, 20) o, generate_series(1, 10) b;

INSERT INTO rpt.dim_tenant (tenant_id, tenant_path, country_code, organization_id, org_unit_type, display_name, parent_tenant_id)
SELECT id, tenant_path, country_code, organization_id, org_unit_type, display_name, parent_tenant_id
FROM identity.tenant;

-- Vehicle v lives in branch (v % 200); about 1% of vehicles are absent on a given day,
-- so added/removed are not all zero.
WITH branches AS (
    SELECT id, tenant_path, row_number() OVER (ORDER BY id) - 1 AS idx
    FROM identity.tenant WHERE org_unit_type = 'BRANCH'
)
INSERT INTO rpt.vehicle_daily_snapshot (snapshot_date, vehicle_id, country_code, owning_tenant_id, owning_tenant_path,
                                        vin, status, has_active_driver, driver_id, unassigned_days, is_new, status_changed)
SELECT CAST(:end_date AS date) - d, v, 'vn', b.id, b.tenant_path, 'RLLV' || lpad(v::text, 13, '0'),
       CASE (v + d / 3) % 20 WHEN 0 THEN 'MAINTENANCE' WHEN 1 THEN 'RETIRED' ELSE 'OPERATIONAL' END,
       (v + d) % 10 <> 0,
       CASE WHEN (v + d) % 10 <> 0 THEN 500000 + v END,
       CASE WHEN (v + d) % 10 <> 0 THEN 0 ELSE v % 12 END,
       false, false
FROM generate_series(0, :days - 1) d
CROSS JOIN generate_series(1, :vehicles) v
JOIN branches b ON b.idx = v % 200
WHERE (v * 7 + d) % 97 <> 0;

INSERT INTO ops.job_run_log (job_name, target_date, status)
SELECT 'fleet_vehicle_snapshot', CAST(:end_date AS date) - d, 'SUCCESS'
FROM generate_series(0, :days - 1) d;

-- One year of rollup rows per scope, for the trend query. Values only need to pass the CHECKs.
INSERT INTO rpt.fleet_daily_rollup (snapshot_date, scope_path, total_vehicles, operational_count, maintenance_count,
                                    retired_count, assigned_count, unassigned_count, unassigned_over_7d,
                                    added_1d, removed_1d, added_7d, removed_7d,
                                    total_drivers, drivers_active, drivers_unassigned)
SELECT CAST(:end_date AS date) - d, t.tenant_path, 500, 450, 40, 10, 470, 30, 5, 3, 2, 12, 9, 480, 470, 10
FROM generate_series(0, 364) d CROSS JOIN rpt.dim_tenant t;

VACUUM ANALYZE rpt.vehicle_daily_snapshot;
VACUUM ANALYZE rpt.fleet_daily_rollup;
VACUUM ANALYZE rpt.dim_tenant;
VACUUM ANALYZE ops.job_run_log;

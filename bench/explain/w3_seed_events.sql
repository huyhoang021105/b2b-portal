-- Synthetic ops.ingest_event volume for the week 3 EXPLAIN (never run on the dev DB).
-- psql -v vehicles=100000 -v days=30, after fleet_seed_volume.sql (same tenant tree, vehicle v in branch v % 200).
--   vehicle.state.changed: one event per vehicle the day before the window, then one every 3rd day
--   telemetry.ping (noise, other event type): one per vehicle every 2nd day
-- With 100k vehicles: ~1.1M vehicle events + ~1.5M telemetry rows.
\set ON_ERROR_STOP on
SET max_parallel_workers_per_gather = 0;     -- see fleet_seed_volume.sql (64 MB /dev/shm)
SET max_parallel_maintenance_workers = 0;

CREATE TEMP TABLE bench_branch AS
SELECT tenant_path, row_number() OVER (ORDER BY id) - 1 AS idx
FROM identity.tenant WHERE org_unit_type = 'BRANCH';

INSERT INTO ops.ingest_event (event_id, occurred_at, event_type, tenant_path, payload)
SELECT gen_random_uuid(), e.occurred_at, e.event_type, e.tenant_path, e.payload
FROM (
    SELECT CAST(DATE '2026-08-23' + d AS timestamp) AT TIME ZONE 'Asia/Ho_Chi_Minh'
               + make_interval(secs => v % 86000)                            AS occurred_at,
           'vehicle.state.changed'                                           AS event_type,
           b.tenant_path,
           jsonb_build_object(
               'vehicle_id', v, 'vin', 'RLLV' || lpad(v::text, 13, '0'), 'organization_id', NULL,
               'status', CASE (v + d) % 20 WHEN 0 THEN 'MAINTENANCE' ELSE 'OPERATIONAL' END,
               'lock_state', 'UNLOCKED', 'sync_status', 'LINKED',
               'driver_id', CASE WHEN (v + d) % 10 <> 0 THEN 500000 + v END, 'deleted_at', NULL) AS payload
    FROM generate_series(0, :days) d
    CROSS JOIN generate_series(1, :vehicles) v
    JOIN bench_branch b ON b.idx = v % 200
    WHERE d = 0 OR (d + v) % 3 = 0
    UNION ALL
    SELECT CAST(DATE '2026-08-23' + d AS timestamp) AT TIME ZONE 'Asia/Ho_Chi_Minh'
               + make_interval(secs => (v * 7) % 86000),
           'telemetry.ping',
           b.tenant_path,
           jsonb_build_object('vehicle_id', v, 'soh', 95.0, 'revision', 1)
    FROM generate_series(1, :days) d
    CROSS JOIN generate_series(1, :vehicles) v
    JOIN bench_branch b ON b.idx = v % 200
    WHERE (d + v) % 2 = 0
) e
-- Rows land on disk in time order, like a live stream: this is what makes BRIN useful
-- (the demo client shuffles its replay instead, see docs/explain-w3-j1.md).
ORDER BY e.occurred_at;

VACUUM ANALYZE ops.ingest_event;

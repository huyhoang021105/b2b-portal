-- EXPLAIN (ANALYZE, BUFFERS) for week 3, run by run_w3_explain.sh before and after V17 + V18.
-- snapshot_read is the SQL of PostgresVehicleStateSourceAdapter with $1 for :day. Keep in sync.

SET max_parallel_workers_per_gather = 0;   -- see fleet_seed_volume.sql

PREPARE snapshot_read(date) AS
WITH last_event AS (
    SELECT DISTINCT ON (CAST(e.payload->>'vehicle_id' AS bigint))
           CAST(e.payload->>'vehicle_id' AS bigint) AS vehicle_id,
           e.tenant_path,
           e.payload
    FROM ops.ingest_event e
    WHERE e.event_type = 'vehicle.state.changed'
      AND e.occurred_at < CAST(CAST($1 AS date) + 1 AS timestamp) AT TIME ZONE 'Asia/Ho_Chi_Minh'
      AND e.payload->>'status' IN ('OPERATIONAL', 'MAINTENANCE', 'RETIRED')
    ORDER BY CAST(e.payload->>'vehicle_id' AS bigint), e.occurred_at DESC, e.event_id DESC
)
SELECT l.vehicle_id,
       t.tenant_id                                    AS owning_tenant_id,
       t.country_code,
       CAST(l.tenant_path AS text)                    AS owning_tenant_path,
       CAST(br.tenant_path AS text)                   AS branch_path,
       CAST(l.payload->>'organization_id' AS bigint)  AS organization_id,
       o.display_name                                 AS org_display_name,
       l.payload->>'vin'                              AS vin,
       l.payload->>'status'                           AS status,
       CAST(l.payload->>'driver_id' AS bigint)        AS driver_id,
       d.full_name                                    AS driver_display
FROM last_event l
LEFT JOIN rpt.dim_tenant t ON t.tenant_path = l.tenant_path
LEFT JOIN LATERAL (
    SELECT b.tenant_path
    FROM rpt.dim_tenant b
    WHERE b.org_unit_type = 'BRANCH' AND l.tenant_path <@ b.tenant_path
    ORDER BY nlevel(b.tenant_path) DESC
    LIMIT 1
) br ON TRUE
LEFT JOIN identity.organization o ON o.id = CAST(l.payload->>'organization_id' AS bigint)
LEFT JOIN biz.driver d ON d.id = CAST(l.payload->>'driver_id' AS bigint)
WHERE l.payload->>'deleted_at' IS NULL
   OR CAST(l.payload->>'deleted_at' AS timestamptz)
      >= CAST(CAST($1 AS date) AS timestamp) AT TIME ZONE 'Asia/Ho_Chi_Minh'
ORDER BY l.vehicle_id;

\echo '### snapshot_read      (job fleet_vehicle_snapshot, D = 2026-09-10, 100k vehicles)'
EXPLAIN (ANALYZE, BUFFERS) EXECUTE snapshot_read('2026-09-10');

\echo '### snapshot_one_day   (rpt.vehicle_daily_snapshot, D = 2026-09-10: partition pruning)'
EXPLAIN (ANALYZE, BUFFERS)
SELECT count(*), count(*) FILTER (WHERE NOT has_active_driver)
FROM rpt.vehicle_daily_snapshot
WHERE snapshot_date = DATE '2026-09-10';

\echo '### snapshot_d_d1_d7   (the three days read by fleet_daily_rollup for D = 2026-09-10)'
EXPLAIN (ANALYZE, BUFFERS)
SELECT count(*)
FROM rpt.vehicle_daily_snapshot
WHERE snapshot_date IN (DATE '2026-09-10', DATE '2026-09-09', DATE '2026-09-03');

\echo '### events_one_day     (ops.ingest_event, all types, one day: BRIN candidate)'
EXPLAIN (ANALYZE, BUFFERS)
SELECT count(*)
FROM ops.ingest_event
WHERE occurred_at >= TIMESTAMPTZ '2026-09-10 00:00:00+07'
  AND occurred_at <  TIMESTAMPTZ '2026-09-11 00:00:00+07';

\echo '### occurred_at_correlation (1 = rows on disk in time order, 0 = shuffled)'
SELECT attname, round(CAST(correlation AS numeric), 3) AS correlation
FROM pg_stats
WHERE schemaname = 'ops' AND tablename = 'ingest_event' AND attname = 'occurred_at';

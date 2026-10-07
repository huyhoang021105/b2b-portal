-- psql ... -v day=2026-09-22 -v vehicle_id=1001 -f bench/check_w4_correction.sql
-- Run against the isolated fixture DB; the supplied day is the measurement day (+07).
SELECT s.snapshot_date, s.vehicle_id, s.revision, s.soh_pct_last, s.cell_temp_max_c,
       s.job_run_id, l.status, l.metadata->>'reason' AS reason
FROM rpt.telemetry_daily_snapshot s
LEFT JOIN ops.job_run_log l ON l.run_id = s.job_run_id
WHERE s.snapshot_date = :'day'::date AND s.vehicle_id = :'vehicle_id'::bigint
ORDER BY s.revision;

WITH latest AS (
    SELECT DISTINCT ON (vehicle_id) * FROM rpt.telemetry_daily_snapshot
    WHERE snapshot_date = :'day'::date ORDER BY vehicle_id, revision DESC
), expected AS (
    SELECT d.tenant_path AS scope_path, count(t.vehicle_id)::integer AS reporting,
           round(avg(t.soh_pct_last),2) AS soh,
           count(*) FILTER (WHERE t.soh_pct_last < 80)::integer AS soh_alerts,
           count(*) FILTER (WHERE t.cell_temp_max_c > 55)::integer AS temp_alerts
    FROM rpt.dim_tenant d LEFT JOIN latest t ON t.owning_tenant_path <@ d.tenant_path
    GROUP BY d.tenant_path
)
SELECT count(*) AS rollup_mismatches_must_be_zero
FROM expected e FULL JOIN (
    SELECT * FROM rpt.telemetry_daily_rollup WHERE snapshot_date = :'day'::date
) r USING (scope_path)
WHERE ROW(e.reporting,e.soh,e.soh_alerts,e.temp_alerts)
      IS DISTINCT FROM ROW(r.vehicles_reporting,r.avg_soh_pct,r.vehicles_soh_below_80,r.vehicles_temp_alert);

SELECT count(*) AS lineage_mismatches_must_be_zero
FROM rpt.telemetry_daily_snapshot s LEFT JOIN ops.job_run_log l ON l.run_id = s.job_run_id
WHERE s.snapshot_date = :'day'::date AND l.status IS DISTINCT FROM 'SUCCESS';

SELECT run_id, job_name, target_date, status, records_processed, metadata
FROM ops.job_run_log
WHERE target_date = :'day'::date AND job_name IN
      ('telemetry_daily_snapshot','telemetry_daily_rollup','backfill_operation','backfill_step')
ORDER BY started_at;

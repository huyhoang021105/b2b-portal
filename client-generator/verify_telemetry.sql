WITH bounds AS (SELECT :'from_day'::date AS first_day, :'to_day'::date AS last_day),
days AS (SELECT generate_series(first_day,last_day,interval '1 day')::date AS day FROM bounds),
raw_grains AS (
    SELECT DISTINCT (occurred_at AT TIME ZONE 'Asia/Ho_Chi_Minh')::date AS day,
        (payload->>'vehicle_id')::bigint AS vehicle_id, COALESCE((payload->>'revision')::int,1) AS revision
    FROM ops.ingest_event, bounds WHERE event_type = 'telemetry.ping'
        AND (occurred_at AT TIME ZONE 'Asia/Ho_Chi_Minh')::date BETWEEN first_day AND last_day
),
snapshots AS (SELECT t.* FROM rpt.telemetry_daily_snapshot t, bounds WHERE snapshot_date BETWEEN first_day AND last_day),
rollups AS (SELECT t.* FROM rpt.telemetry_daily_rollup t, bounds WHERE snapshot_date BETWEEN first_day AND last_day),
latest AS (SELECT DISTINCT ON (snapshot_date,vehicle_id) * FROM snapshots ORDER BY snapshot_date,vehicle_id,revision DESC),
expected AS (
    SELECT d.day, s.tenant_path AS scope,
        (SELECT count(*) FROM rpt.vehicle_daily_snapshot v WHERE v.snapshot_date=d.day AND v.owning_tenant_path <@ s.tenant_path) AS total,
        count(t.vehicle_id) AS reporting, round(avg(t.soh_pct_last)::numeric,2) AS soh,
        count(*) FILTER (WHERE t.soh_pct_last < 80) AS soh_alerts,
        count(*) FILTER (WHERE t.cell_temp_max_c > 55) AS temp_alerts
    FROM days d CROSS JOIN rpt.dim_tenant s
    LEFT JOIN latest t ON t.snapshot_date=d.day AND t.owning_tenant_path <@ s.tenant_path
    GROUP BY d.day,s.tenant_path
)
SELECT 'missing_source_days', count(*) FROM days d WHERE NOT EXISTS(SELECT 1 FROM raw_grains g WHERE g.day=d.day)
UNION ALL SELECT 'missing_snapshots', count(*) FROM raw_grains g LEFT JOIN snapshots t
    ON (t.snapshot_date,t.vehicle_id,t.revision)=(g.day,g.vehicle_id,g.revision) WHERE t.vehicle_id IS NULL
UNION ALL SELECT 'unexpected_snapshots', count(*) FROM snapshots t LEFT JOIN raw_grains g
    ON (t.snapshot_date,t.vehicle_id,t.revision)=(g.day,g.vehicle_id,g.revision) WHERE g.vehicle_id IS NULL
UNION ALL SELECT 'invalid_snapshot_lineage', count(*) FROM snapshots t LEFT JOIN ops.job_run_log l ON l.run_id=t.job_run_id
    WHERE l.run_id IS NULL OR l.status <> 'SUCCESS' OR l.job_name <> 'telemetry_daily_snapshot' OR l.target_date <> t.snapshot_date
UNION ALL SELECT 'missing_rollups', count(*) FROM expected e LEFT JOIN rollups r ON r.snapshot_date=e.day AND r.scope_path=e.scope WHERE r.id IS NULL
UNION ALL SELECT 'unexpected_rollups', count(*) FROM rollups r LEFT JOIN expected e ON r.snapshot_date=e.day AND r.scope_path=e.scope WHERE e.day IS NULL
UNION ALL SELECT 'rollup_metric_mismatches', count(*) FROM expected e JOIN rollups r ON r.snapshot_date=e.day AND r.scope_path=e.scope
    WHERE r.vehicles_total IS DISTINCT FROM e.total OR r.vehicles_reporting IS DISTINCT FROM e.reporting
        OR r.vehicles_silent IS DISTINCT FROM e.total-e.reporting OR r.avg_soh_pct IS DISTINCT FROM e.soh
        OR r.vehicles_soh_below_80 IS DISTINCT FROM e.soh_alerts OR r.vehicles_temp_alert IS DISTINCT FROM e.temp_alerts
        OR r.reporting_rate IS DISTINCT FROM CASE WHEN e.total=0 THEN NULL ELSE round(e.reporting::numeric/e.total,2) END
UNION ALL SELECT 'invalid_rollup_lineage', count(*) FROM rollups r LEFT JOIN ops.job_run_log l ON l.run_id=r.job_run_id
    WHERE l.run_id IS NULL OR l.status <> 'SUCCESS' OR l.job_name <> 'telemetry_daily_rollup' OR l.target_date <> r.snapshot_date
UNION ALL SELECT 'fleet_telemetry_mismatches', count(*) FROM rollups r LEFT JOIN rpt.fleet_daily_rollup f
    ON f.snapshot_date=r.snapshot_date AND f.scope_path=r.scope_path WHERE f.scope_path IS NULL OR f.total_vehicles IS DISTINCT FROM r.vehicles_total;

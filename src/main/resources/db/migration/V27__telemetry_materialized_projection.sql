-- J2 V27 follows Request version V26. Historical migrations remain unchanged.
CREATE MATERIALIZED VIEW rpt.mv_telemetry_vehicle AS
WITH latest AS (
  SELECT DISTINCT ON (snapshot_date,vehicle_id) * FROM rpt.telemetry_daily_snapshot
  ORDER BY snapshot_date,vehicle_id,revision DESC
)
SELECT v.snapshot_date,v.vehicle_id,v.owning_tenant_path,v.vin,v.license_plate,
       t.vehicle_id telemetry_id,t.owning_tenant_path telemetry_owner,t.revision,
       t.data_status,t.odo_end_km,t.soh_pct_last,t.cell_temp_max_c,t.silent_hours,t.job_run_id
FROM rpt.vehicle_daily_snapshot v LEFT JOIN latest t
  ON t.snapshot_date=v.snapshot_date AND t.vehicle_id=v.vehicle_id;
CREATE UNIQUE INDEX uq_mv_telemetry_vehicle ON rpt.mv_telemetry_vehicle(snapshot_date,vehicle_id);
CREATE INDEX idx_mv_telemetry_owner ON rpt.mv_telemetry_vehicle USING gist(owning_tenant_path);

-- The vector and materialized rows are refreshed in the same transaction.
CREATE TABLE ops.telemetry_view_source (
  target_date date PRIMARY KEY,
  fleet_revision bigint NOT NULL,
  telemetry_revision bigint NOT NULL
);

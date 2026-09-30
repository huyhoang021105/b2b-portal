-- V12__rpt_telemetry_align_contract.sql
-- Aligns J2 telemetry reporting tables with Decision 006:
-- 1. Alters rpt.telemetry_daily_snapshot.vehicle_id to BIGINT (matching J1 fleet snapshot vehicle_id).
-- 2. Adds job_run_id UUID column to rpt.telemetry_daily_snapshot, rpt.telemetry_daily_rollup, rpt.request_hourly_rollup for execution lineage.
-- 3. Expands data_status check constraint to support all valid telemetry states.

DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM rpt.telemetry_daily_snapshot)
        OR EXISTS (SELECT 1 FROM rpt.telemetry_daily_rollup) THEN
        RAISE EXCEPTION 'V12 aborted: rpt telemetry tables already contain data';
    END IF;
END $$;

ALTER TABLE rpt.telemetry_daily_snapshot DROP CONSTRAINT IF EXISTS uq_telemetry_daily_snapshot;
ALTER TABLE rpt.telemetry_daily_snapshot DROP CONSTRAINT IF EXISTS chk_telemetry_snapshot_status;

ALTER TABLE rpt.telemetry_daily_snapshot 
    ALTER COLUMN vehicle_id TYPE BIGINT USING vehicle_id::bigint,
    ADD COLUMN IF NOT EXISTS job_run_id UUID,
    ADD CONSTRAINT uq_telemetry_daily_snapshot UNIQUE (snapshot_date, vehicle_id, revision),
    ADD CONSTRAINT chk_telemetry_snapshot_status CHECK (
        data_status IN ('OK', 'PARTIAL', 'MISSING', 'STALE', 'COMPLETE', 'MISSING_START', 'MISSING_END', 'NO_DATA', 'INVALID_READING', 'HOLDER_CHANGED')
    );

ALTER TABLE rpt.telemetry_daily_rollup
    ADD COLUMN IF NOT EXISTS job_run_id UUID;

ALTER TABLE rpt.request_hourly_rollup
    ADD COLUMN IF NOT EXISTS job_run_id UUID;

COMMENT ON COLUMN rpt.telemetry_daily_snapshot.vehicle_id IS 'Vehicle identifier matching rpt.vehicle_daily_snapshot.vehicle_id (BIGINT)';
COMMENT ON COLUMN rpt.telemetry_daily_snapshot.job_run_id IS 'Execution lineage referencing ops.job_run_log.run_id';
COMMENT ON COLUMN rpt.telemetry_daily_rollup.job_run_id IS 'Execution lineage referencing ops.job_run_log.run_id';
COMMENT ON COLUMN rpt.request_hourly_rollup.job_run_id IS 'Execution lineage referencing ops.job_run_log.run_id';

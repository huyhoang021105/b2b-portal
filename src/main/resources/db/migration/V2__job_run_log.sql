-- V2__job_run_log.sql: Unified job execution log table for J1 & J2 batch/snapshot/rollup jobs

CREATE TABLE IF NOT EXISTS ops.job_run_log (
    run_id            UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    job_name          VARCHAR(100) NOT NULL,
    target_date       DATE NOT NULL,
    target_hour       SMALLINT,
    status            VARCHAR(20) NOT NULL,
    started_at        TIMESTAMPTZ NOT NULL DEFAULT now(),
    finished_at       TIMESTAMPTZ,
    duration_ms       BIGINT,
    records_processed INTEGER DEFAULT 0,
    error_message     TEXT,
    metadata          JSONB,
    created_at        TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT chk_job_run_log_status CHECK (status IN ('RUNNING', 'SUCCESS', 'FAILED')),
    CONSTRAINT chk_job_run_log_target_hour CHECK (target_hour IS NULL OR (target_hour >= 0 AND target_hour <= 23))
);

-- Index for searching run history and checking execution status by date and job
CREATE INDEX IF NOT EXISTS idx_job_run_log_lookup 
    ON ops.job_run_log (job_name, target_date, status);

COMMENT ON TABLE ops.job_run_log IS 'Shared execution log for batch, snapshot, and rollup jobs';
COMMENT ON COLUMN ops.job_run_log.run_id IS 'Unique identifier for each job run execution';
COMMENT ON COLUMN ops.job_run_log.job_name IS 'Name of the job (e.g. fleet_daily_snapshot, request_hourly_rollup)';
COMMENT ON COLUMN ops.job_run_log.target_date IS 'Business date processed by the job';
COMMENT ON COLUMN ops.job_run_log.target_hour IS 'Business hour (0-23) for hourly jobs, NULL for daily jobs';
COMMENT ON COLUMN ops.job_run_log.status IS 'Job status: RUNNING, SUCCESS, or FAILED';
COMMENT ON COLUMN ops.job_run_log.duration_ms IS 'Execution duration in milliseconds';
COMMENT ON COLUMN ops.job_run_log.records_processed IS 'Number of records created, rolled up, or processed';
COMMENT ON COLUMN ops.job_run_log.metadata IS 'Additional context in JSON format (e.g. revision, parameters, trigger)';


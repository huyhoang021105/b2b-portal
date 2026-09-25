-- V6__ops_error_case_and_telemetry.sql
-- Creates Action List (ops.error_case) and Telemetry Snapshot & Rollup tables for J2

CREATE TABLE IF NOT EXISTS ops.error_case (
    id                VARCHAR(50) PRIMARY KEY,
    fingerprint       VARCHAR(64) NOT NULL,
    source            VARCHAR(50) NOT NULL,
    source_ref        VARCHAR(100),
    component         VARCHAR(50) NOT NULL,
    error_category    VARCHAR(50) NOT NULL,
    error_code        VARCHAR(100) NOT NULL,
    resource_type     VARCHAR(50),
    resource_id       VARCHAR(100),
    title             VARCHAR(255) NOT NULL,
    detail            TEXT,
    severity          VARCHAR(10) NOT NULL,
    occurrence_count  INTEGER NOT NULL DEFAULT 1,
    first_seen_at     TIMESTAMPTZ NOT NULL DEFAULT now(),
    last_seen_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    status            VARCHAR(20) NOT NULL DEFAULT 'NEW',
    assignee_user_id  VARCHAR(100),
    assigned_at       TIMESTAMPTZ,
    due_at            TIMESTAMPTZ,
    resolved_at       TIMESTAMPTZ,
    resolved_by       VARCHAR(100),
    resolution_note   TEXT,
    created_at        TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at        TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT chk_error_case_severity CHECK (severity IN ('P1', 'P2', 'P3')),
    CONSTRAINT chk_error_case_status CHECK (status IN ('NEW', 'ACKNOWLEDGED', 'IN_PROGRESS', 'RESOLVED', 'WONT_FIX', 'REOPENED'))
);

-- Idempotency requirement from Sổ tay J2:
-- unique index on fingerprint WHERE status NOT IN ('RESOLVED', 'WONT_FIX')
CREATE UNIQUE INDEX IF NOT EXISTS uq_error_case_active_fingerprint 
    ON ops.error_case (fingerprint) 
    WHERE status NOT IN ('RESOLVED', 'WONT_FIX');

CREATE INDEX IF NOT EXISTS idx_error_case_status_severity 
    ON ops.error_case (status, severity, due_at);

CREATE INDEX IF NOT EXISTS idx_error_case_assignee 
    ON ops.error_case (assignee_user_id, status);

COMMENT ON TABLE ops.error_case IS 'Action List: Deduplicated operational issues aggregated by fingerprint';
COMMENT ON COLUMN ops.error_case.fingerprint IS 'MD5/SHA256 hash of (source, component, error_code, resource_type, resource_id) without correlation_id or timestamp';
COMMENT ON COLUMN ops.error_case.occurrence_count IS 'Number of occurrences collapsed into this single case';

-- Daily telemetry snapshot with revision support for late-arriving data
CREATE TABLE IF NOT EXISTS rpt.telemetry_daily_snapshot (
    id                  BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    snapshot_date       DATE NOT NULL,
    vehicle_id          VARCHAR(50) NOT NULL,
    revision            INTEGER NOT NULL DEFAULT 1,
    country_code        VARCHAR(2) NOT NULL DEFAULT 'vn',
    organization_id     BIGINT,
    owning_tenant_path  ltree,
    vin                 VARCHAR(50),
    distance_km         NUMERIC(10, 2),
    odo_end_km          NUMERIC(10, 2),
    trip_count          INTEGER DEFAULT 0,
    moving_minutes      INTEGER DEFAULT 0,
    soc_pct_last        NUMERIC(5, 2),
    soh_pct_last        NUMERIC(5, 2),
    charge_cycles       INTEGER DEFAULT 0,
    cell_temp_max_c     NUMERIC(5, 2),
    charging_sessions   INTEGER DEFAULT 0,
    last_seen_at        TIMESTAMPTZ,
    silent_hours        NUMERIC(6, 1),
    data_status         VARCHAR(20) NOT NULL,
    created_at          TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_telemetry_daily_snapshot UNIQUE (snapshot_date, vehicle_id, revision),
    CONSTRAINT chk_telemetry_snapshot_status CHECK (data_status IN ('OK', 'PARTIAL', 'MISSING', 'STALE'))
);

CREATE INDEX IF NOT EXISTS idx_telemetry_snapshot_scope 
    ON rpt.telemetry_daily_snapshot (snapshot_date, owning_tenant_path);

CREATE INDEX IF NOT EXISTS idx_telemetry_snapshot_status 
    ON rpt.telemetry_daily_snapshot (snapshot_date, data_status);

COMMENT ON TABLE rpt.telemetry_daily_snapshot IS 'Daily vehicle telemetry state snapshot with revision support for late-arriving data';
COMMENT ON COLUMN rpt.telemetry_daily_snapshot.revision IS 'Revision number (1 for initial snapshot, 2+ when late telemetry arrives)';

-- Daily telemetry rollup across tenant hierarchy reading highest revision
CREATE TABLE IF NOT EXISTS rpt.telemetry_daily_rollup (
    id                    BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    snapshot_date         DATE NOT NULL,
    scope_path            ltree NOT NULL,
    vehicles_total        INTEGER NOT NULL DEFAULT 0,
    vehicles_reporting    INTEGER NOT NULL DEFAULT 0,
    vehicles_silent       INTEGER NOT NULL DEFAULT 0,
    reporting_rate        NUMERIC(5, 2),
    total_distance_km     NUMERIC(12, 2) DEFAULT 0,
    avg_distance_km       NUMERIC(10, 2) DEFAULT 0,
    total_trips           INTEGER DEFAULT 0,
    avg_trip_distance_km  NUMERIC(10, 2) DEFAULT 0,
    avg_soc_pct           NUMERIC(5, 2),
    avg_soh_pct           NUMERIC(5, 2),
    vehicles_soh_below_80 INTEGER DEFAULT 0,
    vehicles_temp_alert   INTEGER DEFAULT 0,
    created_at            TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at            TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_telemetry_daily_rollup UNIQUE (snapshot_date, scope_path)
);

CREATE INDEX IF NOT EXISTS idx_telemetry_rollup_scope 
    ON rpt.telemetry_daily_rollup (snapshot_date, scope_path);

COMMENT ON TABLE rpt.telemetry_daily_rollup IS 'Daily aggregated telemetry metrics rolled up by tenant hierarchy';


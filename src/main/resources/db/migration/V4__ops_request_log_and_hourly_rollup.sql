-- V4__ops_request_log_and_hourly_rollup.sql
-- Creates raw HTTP request log and hourly aggregated request rollup tables for J2

CREATE TABLE IF NOT EXISTS ops.request_log (
    id              BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    occurred_at     TIMESTAMPTZ NOT NULL,
    country_code    VARCHAR(2) NOT NULL,
    tenant_path     ltree NOT NULL,
    organization_id BIGINT,
    actor_user_id   BIGINT,
    request_id      UUID NOT NULL,
    correlation_id  VARCHAR(100),
    http_method     VARCHAR(10) NOT NULL,
    route_template  VARCHAR(255) NOT NULL,
    http_status     SMALLINT NOT NULL,
    duration_ms     INTEGER NOT NULL,
    outcome         VARCHAR(20) NOT NULL,
    component       VARCHAR(50) NOT NULL,
    error_code      VARCHAR(100),
    error_category  VARCHAR(50),
    upstream        VARCHAR(100),
    message_trunc   TEXT,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT chk_request_log_outcome CHECK (outcome IN ('SUCCESS', 'CLIENT_ERROR', 'SERVER_ERROR', 'TIMEOUT')),
    CONSTRAINT chk_request_log_error_category CHECK (error_category IS NULL OR error_category IN ('VALIDATION', 'AUTHZ', 'INTEGRATION', 'DATA', 'INFRA'))
);

CREATE INDEX IF NOT EXISTS idx_request_log_perf 
    ON ops.request_log (occurred_at, component, route_template);

CREATE INDEX IF NOT EXISTS idx_request_log_scope 
    ON ops.request_log USING gist (tenant_path);

CREATE INDEX IF NOT EXISTS idx_request_log_request_id 
    ON ops.request_log (request_id);

COMMENT ON TABLE ops.request_log IS 'Raw HTTP request log across all portal and backend services';
COMMENT ON COLUMN ops.request_log.occurred_at IS 'Timestamp when the HTTP request was handled';
COMMENT ON COLUMN ops.request_log.tenant_path IS 'Scope path (ltree) of the tenant originating the request';
COMMENT ON COLUMN ops.request_log.duration_ms IS 'Server-side request processing duration in milliseconds';
COMMENT ON COLUMN ops.request_log.outcome IS 'High-level outcome: SUCCESS, CLIENT_ERROR, SERVER_ERROR, TIMEOUT';

-- Hourly request rollup with idempotency unique constraint on (bucket_hour, component, route_template, error_category)
CREATE TABLE IF NOT EXISTS rpt.request_hourly_rollup (
    id                BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    bucket_hour       TIMESTAMPTZ NOT NULL,
    component         VARCHAR(50) NOT NULL,
    route_template    VARCHAR(255) NOT NULL,
    error_category    VARCHAR(50) NOT NULL DEFAULT 'NONE',
    total_requests    INTEGER NOT NULL DEFAULT 0,
    error_count       INTEGER NOT NULL DEFAULT 0,
    error_rate        NUMERIC(5, 2),
    client_error_4xx  INTEGER NOT NULL DEFAULT 0,
    server_error_5xx  INTEGER NOT NULL DEFAULT 0,
    timeout_count     INTEGER NOT NULL DEFAULT 0,
    p50_duration_ms   INTEGER,
    p95_duration_ms   INTEGER,
    p99_duration_ms   INTEGER,
    created_at        TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at        TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_request_hourly_rollup UNIQUE (bucket_hour, component, route_template, error_category)
);

CREATE INDEX IF NOT EXISTS idx_request_hourly_rollup_lookup 
    ON rpt.request_hourly_rollup (bucket_hour, component, route_template);

COMMENT ON TABLE rpt.request_hourly_rollup IS 'Hourly rollup of HTTP request statistics and latency percentiles';
COMMENT ON COLUMN rpt.request_hourly_rollup.bucket_hour IS 'Start of the 1-hour window in UTC/local timezone';
COMMENT ON COLUMN rpt.request_hourly_rollup.error_rate IS 'Calculated error rate as a percentage (0.00 to 100.00)';
COMMENT ON COLUMN rpt.request_hourly_rollup.p50_duration_ms IS 'Median latency computed with PERCENTILE_CONT(0.50)';
COMMENT ON COLUMN rpt.request_hourly_rollup.p95_duration_ms IS '95th percentile latency computed with PERCENTILE_CONT(0.95)';
COMMENT ON COLUMN rpt.request_hourly_rollup.p99_duration_ms IS '99th percentile latency computed with PERCENTILE_CONT(0.99)';


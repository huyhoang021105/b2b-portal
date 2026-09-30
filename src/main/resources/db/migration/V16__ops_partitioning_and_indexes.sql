-- V16__ops_partitioning_and_indexes.sql
-- Week 3 Database Optimization:
-- 1. Declarative Range Partitioning for ops.request_log by occurred_at
-- 2. Declarative Range Partitioning for rpt.request_hourly_rollup by bucket_hour
-- 3. BRIN Indexes on time-series timestamp columns
-- 4. Partial Indexes on ops.error_case for active (unresolved) cases

-- 1. Partition ops.request_log (Range by occurred_at)
ALTER TABLE ops.request_log RENAME TO request_log_old;
ALTER TABLE ops.request_log_old DROP CONSTRAINT IF EXISTS chk_request_log_outcome;
ALTER TABLE ops.request_log_old DROP CONSTRAINT IF EXISTS chk_request_log_error_category;
DROP INDEX IF EXISTS ops.idx_request_log_perf;
DROP INDEX IF EXISTS ops.idx_request_log_scope;
DROP INDEX IF EXISTS ops.idx_request_log_request_id;

CREATE TABLE ops.request_log (
    id              BIGINT GENERATED ALWAYS AS IDENTITY,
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
    CONSTRAINT chk_request_log_error_category CHECK (error_category IS NULL OR error_category IN ('VALIDATION', 'AUTHZ', 'INTEGRATION', 'DATA', 'INFRA')),
    PRIMARY KEY (id, occurred_at)
) PARTITION BY RANGE (occurred_at);

CREATE TABLE IF NOT EXISTS ops.request_log_2026_08 PARTITION OF ops.request_log
    FOR VALUES FROM ('2026-08-01 00:00:00+00') TO ('2026-09-01 00:00:00+00');
CREATE TABLE IF NOT EXISTS ops.request_log_2026_09 PARTITION OF ops.request_log
    FOR VALUES FROM ('2026-09-01 00:00:00+00') TO ('2026-10-01 00:00:00+00');
CREATE TABLE IF NOT EXISTS ops.request_log_2026_10 PARTITION OF ops.request_log
    FOR VALUES FROM ('2026-10-01 00:00:00+00') TO ('2026-11-01 00:00:00+00');
CREATE TABLE IF NOT EXISTS ops.request_log_default PARTITION OF ops.request_log DEFAULT;

INSERT INTO ops.request_log (
    id, occurred_at, country_code, tenant_path, organization_id, actor_user_id,
    request_id, correlation_id, http_method, route_template, http_status,
    duration_ms, outcome, component, error_code, error_category, upstream,
    message_trunc, created_at
)
OVERRIDING SYSTEM VALUE
SELECT
    id, occurred_at, country_code, tenant_path, organization_id, actor_user_id,
    request_id, correlation_id, http_method, route_template, http_status,
    duration_ms, outcome, component, error_code, error_category, upstream,
    message_trunc, created_at
FROM ops.request_log_old;

DROP TABLE ops.request_log_old;

SELECT setval(
    pg_get_serial_sequence('ops.request_log', 'id'),
    COALESCE((SELECT MAX(id) FROM ops.request_log), 1),
    (SELECT MAX(id) FROM ops.request_log) IS NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_request_log_perf ON ops.request_log (occurred_at, component, route_template);
CREATE INDEX IF NOT EXISTS idx_request_log_scope ON ops.request_log USING gist (tenant_path);
CREATE INDEX IF NOT EXISTS idx_request_log_request_id ON ops.request_log (request_id);
CREATE INDEX IF NOT EXISTS idx_request_log_occurred_at_brin ON ops.request_log USING brin (occurred_at);

-- 2. Partition rpt.request_hourly_rollup (Range by bucket_hour)
ALTER TABLE rpt.request_hourly_rollup RENAME TO request_hourly_rollup_old;
ALTER TABLE rpt.request_hourly_rollup_old DROP CONSTRAINT IF EXISTS uq_request_hourly_rollup;
DROP INDEX IF EXISTS rpt.idx_request_hourly_rollup_lookup;

CREATE TABLE rpt.request_hourly_rollup (
    id                BIGINT GENERATED ALWAYS AS IDENTITY,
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
    job_run_id        UUID,
    CONSTRAINT pk_request_hourly_rollup PRIMARY KEY (id, bucket_hour),
    CONSTRAINT uq_request_hourly_rollup UNIQUE (bucket_hour, component, route_template, error_category)
) PARTITION BY RANGE (bucket_hour);

CREATE TABLE IF NOT EXISTS rpt.request_hourly_rollup_2026_08 PARTITION OF rpt.request_hourly_rollup
    FOR VALUES FROM ('2026-08-01 00:00:00+00') TO ('2026-09-01 00:00:00+00');
CREATE TABLE IF NOT EXISTS rpt.request_hourly_rollup_2026_09 PARTITION OF rpt.request_hourly_rollup
    FOR VALUES FROM ('2026-09-01 00:00:00+00') TO ('2026-10-01 00:00:00+00');
CREATE TABLE IF NOT EXISTS rpt.request_hourly_rollup_2026_10 PARTITION OF rpt.request_hourly_rollup
    FOR VALUES FROM ('2026-10-01 00:00:00+00') TO ('2026-11-01 00:00:00+00');
CREATE TABLE IF NOT EXISTS rpt.request_hourly_rollup_default PARTITION OF rpt.request_hourly_rollup DEFAULT;

INSERT INTO rpt.request_hourly_rollup (
    id, bucket_hour, component, route_template, error_category, total_requests,
    error_count, error_rate, client_error_4xx, server_error_5xx, timeout_count,
    p50_duration_ms, p95_duration_ms, p99_duration_ms, created_at, updated_at, job_run_id
)
OVERRIDING SYSTEM VALUE
SELECT
    id, bucket_hour, component, route_template, error_category, total_requests,
    error_count, error_rate, client_error_4xx, server_error_5xx, timeout_count,
    p50_duration_ms, p95_duration_ms, p99_duration_ms, created_at, updated_at, job_run_id
FROM rpt.request_hourly_rollup_old;

DROP TABLE rpt.request_hourly_rollup_old;

SELECT setval(
    pg_get_serial_sequence('rpt.request_hourly_rollup', 'id'),
    COALESCE((SELECT MAX(id) FROM rpt.request_hourly_rollup), 1),
    (SELECT MAX(id) FROM rpt.request_hourly_rollup) IS NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_request_hourly_rollup_lookup ON rpt.request_hourly_rollup (bucket_hour, component, route_template);
CREATE INDEX IF NOT EXISTS idx_request_hourly_rollup_bucket_hour_brin ON rpt.request_hourly_rollup USING brin (bucket_hour);

-- 3. Partial indexes on ops.error_case for unresolved cases
CREATE INDEX IF NOT EXISTS idx_error_case_active_lookup ON ops.error_case (component, last_seen_at DESC) WHERE status NOT IN ('RESOLVED', 'WONT_FIX');
CREATE INDEX IF NOT EXISTS idx_error_case_active_severity ON ops.error_case (severity, last_seen_at DESC) WHERE status NOT IN ('RESOLVED', 'WONT_FIX');

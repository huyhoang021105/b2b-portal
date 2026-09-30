-- Synthetic volume for EXPLAIN (ANALYZE, BUFFERS) testing on Track J2
\set ON_ERROR_STOP on
SET max_parallel_workers_per_gather = 0;
SET max_parallel_maintenance_workers = 0;

-- 1. Seed tenant hierarchy if needed
INSERT INTO identity.biz_type (id, tier, display_name)
VALUES ('HQ', 'SYSTEM', 'HQ'), ('FLEET', 'BUSINESS', 'Fleet') ON CONFLICT DO NOTHING;

INSERT INTO identity.organization (id, country_code, slug, display_name)
SELECT 100 + o, 'vn', 'org-' || lpad(o::text, 2, '0'), 'Org ' || o FROM generate_series(1, 10) o ON CONFLICT DO NOTHING;

INSERT INTO identity.tenant (id, country_code, tenant_path, parent_tenant_id, biz_type_id, org_unit_type, display_name, organization_id)
SELECT 1, 'vn', 'vn', NULL, 'HQ', NULL, 'Viet Nam', NULL UNION ALL
SELECT 1000 + o, 'vn', ('vn.org_' || lpad(o::text, 2, '0'))::ltree, 1, 'FLEET', 'REGION', 'Org ' || o, 100 + o
FROM generate_series(1, 10) o ON CONFLICT DO NOTHING;

-- 2. Seed ops.request_log with synthetic requests across August & September 2026
INSERT INTO ops.request_log (
    occurred_at, country_code, tenant_path, organization_id, actor_user_id,
    request_id, correlation_id, http_method, route_template, http_status,
    duration_ms, outcome, component, error_code, error_category, upstream, message_trunc, created_at
)
SELECT
    '2026-08-15 00:00:00+00'::timestamptz + (s * interval '15 seconds'),
    'vn', CASE (s % 10) WHEN 0 THEN 'vn'::ltree ELSE ('vn.org_' || lpad((s % 10)::text, 2, '0'))::ltree END,
    100 + (s % 10), 1000 + (s % 500), gen_random_uuid(), 'corr-' || s,
    (ARRAY['GET', 'POST', 'PUT', 'DELETE'])[1 + (s % 4)],
    (ARRAY['/api/v1/telemetry/ping', '/api/v1/reports/fleet-overview', '/api/v1/auth/login', '/api/v1/events', '/api/v1/health'])[1 + (s % 5)],
    CASE WHEN s % 100 = 99 THEN 504 WHEN s % 100 = 98 THEN 500 WHEN s % 100 >= 95 THEN 400 ELSE 200 END,
    (20 + (s % 180) + CASE WHEN s % 100 >= 95 THEN 500 ELSE 0 END)::integer,
    CASE WHEN (s % 100) = 99 THEN 'TIMEOUT' WHEN (s % 100) = 98 THEN 'SERVER_ERROR' WHEN (s % 100) >= 95 THEN 'CLIENT_ERROR' ELSE 'SUCCESS' END,
    (ARRAY['api-gateway', 'auth-service', 'report-service', 'telemetry-service'])[1 + (s % 4)],
    CASE WHEN (s % 100) >= 95 THEN 'ERR_' || (s % 10) ELSE NULL END,
    CASE WHEN (s % 100) = 99 THEN 'INFRA' WHEN (s % 100) = 98 THEN 'INTEGRATION' WHEN (s % 100) >= 95 THEN 'VALIDATION' ELSE NULL END,
    CASE WHEN (s % 100) >= 98 THEN 'upstream-srv-' || (s % 3) ELSE NULL END,
    CASE WHEN (s % 100) >= 95 THEN 'Error during request' ELSE NULL END,
    '2026-08-15 00:00:00+00'::timestamptz + (s * interval '15 seconds')
FROM generate_series(1, :requests) s;

-- 3. Seed ops.error_case (90% resolved, 10% active)
INSERT INTO ops.error_case (
    id, fingerprint, source, source_ref, component, error_category,
    error_code, resource_type, resource_id, title, detail, severity,
    occurrence_count, first_seen_at, last_seen_at, status, created_at, updated_at
)
SELECT
    'case-' || s, md5('fingerprint-' || s),
    (ARRAY['api', 'batch', 'telemetry'])[1 + (s % 3)], 'ref-' || s,
    (ARRAY['api-gateway', 'auth-service', 'report-service', 'telemetry-service'])[1 + (s % 4)],
    'INTEGRATION', 'ERR_CODE_' || (s % 20), 'device', 'dev-' || (s % 100),
    'Issue in component ' || (s % 4), 'Detail log ' || s,
    (ARRAY['P1', 'P2', 'P3'])[1 + (s % 3)], (s % 50 + 1),
    '2026-09-01 00:00:00+00'::timestamptz + (s * interval '10 minutes'),
    '2026-09-10 00:00:00+00'::timestamptz + (s * interval '10 minutes'),
    CASE WHEN s % 10 = 0 THEN 'NEW' WHEN s % 10 = 1 THEN 'IN_PROGRESS' WHEN s % 20 = 2 THEN 'REOPENED' WHEN s % 10 = 3 THEN 'WONT_FIX' ELSE 'RESOLVED' END,
    now(), now()
FROM generate_series(1, :cases) s;

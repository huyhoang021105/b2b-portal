-- SYNTHETIC UAT DEMO ONLY. No production HTTP request collector is implemented here.
\set ON_ERROR_STOP on
\if :{?from_date}
\else
\set from_date '2026-08-24'
\endif
\if :{?to_date}
\else
\set to_date '2026-09-22'
\endif
\if :{?scope_path}
\else
\set scope_path 'vn.xanh_ha_noi'
\endif

BEGIN ISOLATION LEVEL READ COMMITTED;
SET LOCAL statement_timeout = '60s';
SELECT pg_advisory_xact_lock(20261013, 4242);
CREATE TEMP TABLE request_demo_config ON COMMIT DROP AS
SELECT :'from_date'::date AS first_day, :'to_date'::date AS last_day, :'scope_path'::ltree AS scope;
DO $$ BEGIN
    IF EXISTS (SELECT 1 FROM request_demo_config WHERE last_day < first_day OR last_day - first_day >= 31) THEN
        RAISE EXCEPTION 'demo range must contain 1..31 days';
    END IF;
    IF NOT EXISTS (SELECT 1 FROM rpt.dim_tenant t, request_demo_config c WHERE t.tenant_path <@ c.scope) THEN
        RAISE EXCEPTION 'demo scope must match existing rpt.dim_tenant rows';
    END IF;
    IF (SELECT count(*) * (c.last_day - c.first_day + 1) * 480
            FROM rpt.dim_tenant t, request_demo_config c WHERE t.tenant_path <@ c.scope
            GROUP BY c.first_day, c.last_day) > 200000 THEN
        RAISE EXCEPTION 'demo is limited to 200000 requests; narrow scope or range';
    END IF;
END $$;

WITH samples AS (
    SELECT c.first_day + d AS day, t.tenant_path,
        split_part(t.tenant_path::text, '.', 1) AS country, h, n
    FROM request_demo_config c
    CROSS JOIN generate_series(0, c.last_day - c.first_day) d
    CROSS JOIN generate_series(0, 23) h CROSS JOIN generate_series(0, 19) n
    JOIN rpt.dim_tenant t ON t.tenant_path <@ c.scope
), requests AS (
    SELECT *, (day::timestamp + make_interval(hours => h, mins => n * 2))
            AT TIME ZONE 'Asia/Ho_Chi_Minh' AS occurred,
        md5('j2-uat-request-demo-v1|' || day || '|' || tenant_path::text || '|' || h || '|' || n)::uuid AS request_uuid,
        CASE WHEN h = 2 AND n = 8 THEN 'TIMEOUT'
             WHEN h = 2 AND n < 8 OR n = 1 THEN 'SERVER_ERROR'
             WHEN n = 0 THEN 'CLIENT_ERROR' ELSE 'SUCCESS' END AS result
    FROM samples
)
INSERT INTO ops.request_log(occurred_at,country_code,tenant_path,request_id,correlation_id,http_method,
    route_template,http_status,duration_ms,outcome,component,error_category,error_code,message_trunc)
SELECT occurred,country,tenant_path,request_uuid,'j2-uat-request-demo-v1','GET',
    CASE WHEN n % 2 = 0 THEN '/demo/vehicles' ELSE '/demo/telemetry' END,
    CASE result WHEN 'SUCCESS' THEN 200 WHEN 'CLIENT_ERROR' THEN 400 WHEN 'SERVER_ERROR' THEN 500 ELSE 0 END,
    CASE WHEN h = 2 THEN 400 + n * 100 ELSE 20 + n * 7 END,result,'demo-request-log',
    CASE result WHEN 'CLIENT_ERROR' THEN 'VALIDATION' WHEN 'SERVER_ERROR' THEN 'INFRA' WHEN 'TIMEOUT' THEN 'INTEGRATION' END,
    CASE WHEN result <> 'SUCCESS' THEN 'DEMO_' || result END,
    'SYNTHETIC UAT DEMO; not production request telemetry'
FROM requests r WHERE NOT EXISTS (SELECT 1 FROM ops.request_log existing WHERE existing.request_id = r.request_uuid);

SELECT component, count(*) AS demo_rows, min(occurred_at) AS first_request, max(occurred_at) AS last_request
FROM ops.request_log WHERE correlation_id = 'j2-uat-request-demo-v1' GROUP BY component;
COMMIT;

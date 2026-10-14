-- SYNTHETIC UAT DEMO ONLY (v2). No production HTTP request collector is implemented here.
-- v1 (seed_request_log_demo.sql) gave every day/node/hour the same 20 requests, so the
-- request panels looked identical whatever date or scope was picked. v2 keeps v1's safety
-- rails (advisory lock, range/scope/volume checks, INSERT-only, skip existing request_id)
-- and varies traffic DETERMINISTICALLY: every number below is derived from
-- md5(marker|day|tenant|hour|n), so a re-run reproduces the same rows and adds nothing.
--
--   volume   per node size (6..28 req/h at peak) x office-hours curve x weekday factor
--   errors   per node-day base rate 1..7 %; 4xx ~2/3, 5xx ~1/3 of it
--   latency  per node base 25..110 ms, long-tailed per request
--   02:00    batch spike on ~60 % of node-days, strength varies (some days none)
--   incident ~12 % of node-days get one random business hour with 5xx/timeouts + slow
--
-- Optional: -v replace_v1=1 deletes the v1 marker rows (correlation_id
-- 'j2-uat-request-demo-v1', component 'demo-request-log') in the SAME transaction, so the
-- flat v1 baseline stops being added on top. Nothing else is ever updated or deleted.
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
\set scope_path 'vn'
\endif
\if :{?replace_v1}
\else
\set replace_v1 0
\endif

BEGIN ISOLATION LEVEL READ COMMITTED;
SET LOCAL statement_timeout = '90s';
SELECT pg_advisory_xact_lock(20261013, 4242);   -- same key as v1: v1 and v2 never interleave

-- Uniform [0,1) from a text key (first 31 bits of md5).
CREATE FUNCTION pg_temp.u(k text) RETURNS double precision LANGUAGE sql IMMUTABLE AS
$$ SELECT (('x' || substr(md5(k), 1, 8))::bit(32)::int & 2147483647) / 2147483648.0 $$;

CREATE TEMP TABLE request_demo_config ON COMMIT DROP AS
SELECT :'from_date'::date AS first_day, :'to_date'::date AS last_day, :'scope_path'::ltree AS scope,
       'j2-uat-request-demo-v2'::text AS marker;

DO $$ BEGIN
    IF EXISTS (SELECT 1 FROM request_demo_config WHERE last_day < first_day OR last_day - first_day >= 31) THEN
        RAISE EXCEPTION 'demo range must contain 1..31 days';
    END IF;
    IF NOT EXISTS (SELECT 1 FROM rpt.dim_tenant t, request_demo_config c WHERE t.tenant_path <@ c.scope) THEN
        RAISE EXCEPTION 'demo scope must match existing rpt.dim_tenant rows';
    END IF;
END $$;

-- Per node-day-hour plan: how many requests, error rate, latency base, spike/incident flags.
CREATE TEMP TABLE request_demo_plan ON COMMIT DROP AS
WITH nodes AS (
    SELECT t.tenant_path, split_part(t.tenant_path::text, '.', 1) AS country,
           6 + floor(pg_temp.u('size|' || t.tenant_path::text) * 23)::int AS peak_per_hour,
           25 + floor(pg_temp.u('lat|' || t.tenant_path::text) * 86)::int AS base_ms
    FROM rpt.dim_tenant t, request_demo_config c WHERE t.tenant_path <@ c.scope
), days AS (
    SELECT c.first_day + d AS day, c.marker FROM request_demo_config c
    CROSS JOIN generate_series(0, c.last_day - c.first_day) d
), node_days AS (
    SELECT n.*, d.day, d.marker,
           CASE WHEN extract(isodow FROM d.day) >= 6 THEN 0.45 ELSE 1.0 END
             * (0.8 + 0.4 * pg_temp.u('dayvol|' || d.day || '|' || n.tenant_path::text)) AS day_factor,
           0.01 + 0.06 * pg_temp.u('err|' || d.day || '|' || n.tenant_path::text) AS err_rate,
           pg_temp.u('spike|' || d.day || '|' || n.tenant_path::text) AS spike_roll,
           pg_temp.u('inc|' || d.day || '|' || n.tenant_path::text) AS incident_roll,
           9 + floor(pg_temp.u('inch|' || d.day || '|' || n.tenant_path::text) * 9)::int AS incident_hour
    FROM nodes n CROSS JOIN days d
)
SELECT nd.*, h,
       -- office-hours curve: night 0.25, ramp 07-08, peak 09-17, evening 0.5
       greatest(1, round(nd.peak_per_hour * nd.day_factor *
           CASE WHEN h BETWEEN 9 AND 17 THEN 1.0 WHEN h IN (7, 8, 18, 19) THEN 0.6
                WHEN h BETWEEN 20 AND 22 THEN 0.5 ELSE 0.25 END))::int AS volume,
       (h = 2 AND nd.spike_roll < 0.6) AS is_spike,
       (nd.incident_roll < 0.12 AND h = nd.incident_hour) AS is_incident
FROM node_days nd CROSS JOIN generate_series(0, 23) h;

DO $$ BEGIN
    IF (SELECT sum(volume + CASE WHEN is_spike THEN 12 ELSE 0 END) FROM request_demo_plan) > 200000 THEN
        RAISE EXCEPTION 'demo is limited to 200000 requests; narrow scope or range';
    END IF;
END $$;

\if :replace_v1
DELETE FROM ops.request_log
WHERE correlation_id = 'j2-uat-request-demo-v1' AND component = 'demo-request-log';
\endif

WITH requests AS (
    SELECT p.*, n,
           (p.day::timestamp + make_interval(hours => p.h,
                secs => floor(pg_temp.u('ts|' || p.day || '|' || p.tenant_path::text || '|' || p.h || '|' || n) * 3600)::int))
               AT TIME ZONE 'Asia/Ho_Chi_Minh' AS occurred,
           md5(p.marker || '|' || p.day || '|' || p.tenant_path::text || '|' || p.h || '|' || n)::uuid AS request_uuid,
           pg_temp.u('r|' || p.day || '|' || p.tenant_path::text || '|' || p.h || '|' || n) AS r,
           pg_temp.u('l|' || p.day || '|' || p.tenant_path::text || '|' || p.h || '|' || n) AS l
    FROM request_demo_plan p
    -- spike hours get up to 12 extra batch requests on top of the normal volume
    CROSS JOIN LATERAL generate_series(0, p.volume - 1 + CASE WHEN p.is_spike THEN 12 ELSE 0 END) n
), classified AS (
    SELECT *,
        CASE
            WHEN is_incident AND r < 0.35 THEN 'SERVER_ERROR'
            WHEN is_incident AND r < 0.50 THEN 'TIMEOUT'
            WHEN is_spike AND n >= volume AND r < 0.55 + 0.4 * spike_roll THEN 'SERVER_ERROR'
            WHEN is_spike AND n >= volume AND r < 0.70 + 0.3 * spike_roll THEN 'TIMEOUT'
            WHEN r < err_rate * 0.65 THEN 'CLIENT_ERROR'
            WHEN r < err_rate THEN 'SERVER_ERROR'
            WHEN r < err_rate + 0.003 THEN 'TIMEOUT'
            ELSE 'SUCCESS' END AS result
    FROM requests
)
INSERT INTO ops.request_log(occurred_at,country_code,tenant_path,request_id,correlation_id,http_method,
    route_template,http_status,duration_ms,outcome,component,error_category,error_code,message_trunc)
SELECT occurred, country, tenant_path, request_uuid, marker,
    CASE WHEN l < 0.15 THEN 'POST' ELSE 'GET' END,
    (ARRAY['/demo/vehicles','/demo/telemetry','/demo/error-cases','/demo/exports'])[1 + floor(l * 4)::int],
    CASE result WHEN 'SUCCESS' THEN 200 WHEN 'CLIENT_ERROR' THEN (ARRAY[400,403,404])[1 + floor(r * 1000)::int % 3]
                WHEN 'SERVER_ERROR' THEN (ARRAY[500,502,503])[1 + floor(r * 1000)::int % 3] ELSE 504 END,
    -- long tail: base x (1 + 4*l^4); spikes/incidents 6-15x slower; timeouts ~5s
    CASE WHEN result = 'TIMEOUT' THEN 4500 + floor(l * 1500)::int
         ELSE round(base_ms * (1 + 4 * power(l, 4)) *
              CASE WHEN is_incident THEN 6 + 9 * l WHEN is_spike AND n >= volume THEN 4 + 6 * l ELSE 1 END)::int END,
    result, 'demo-request-log',
    CASE result WHEN 'CLIENT_ERROR' THEN (ARRAY['VALIDATION','AUTHZ'])[1 + floor(r * 1000)::int % 2]
                WHEN 'SERVER_ERROR' THEN (ARRAY['INFRA','DATA'])[1 + floor(r * 1000)::int % 2]
                WHEN 'TIMEOUT' THEN 'INTEGRATION' END,
    CASE WHEN result <> 'SUCCESS' THEN 'DEMO_' || result END,
    'SYNTHETIC UAT DEMO v2; not production request telemetry'
FROM classified c
WHERE NOT EXISTS (SELECT 1 FROM ops.request_log existing WHERE existing.request_id = c.request_uuid);

SELECT correlation_id, count(*) AS demo_rows, min(occurred_at) AS first_request, max(occurred_at) AS last_request
FROM ops.request_log WHERE component = 'demo-request-log' GROUP BY correlation_id ORDER BY 1;
COMMIT;

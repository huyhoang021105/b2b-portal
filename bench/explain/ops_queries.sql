-- EXPLAIN (ANALYZE, BUFFERS) for Track J2 database operations.
SET max_parallel_workers_per_gather = 0;

-- Query 1: Hourly Rollup calculation on ops.request_log (PostgresRequestHourlyRollupRepositoryAdapter)
\echo '### query1_hourly_rollup_1h'
EXPLAIN (ANALYZE, BUFFERS)
SELECT
    date_trunc('hour', occurred_at) AS bucket_hour, component, route_template,
    COALESCE(error_category, 'NONE') AS error_category, COUNT(*) AS total_requests,
    COUNT(*) FILTER (WHERE outcome != 'SUCCESS') AS error_count,
    ROUND((COUNT(*) FILTER (WHERE outcome != 'SUCCESS') * 100.0) / NULLIF(COUNT(*), 0), 2) AS error_rate,
    COUNT(*) FILTER (WHERE outcome = 'CLIENT_ERROR') AS client_error_4xx,
    COUNT(*) FILTER (WHERE outcome = 'SERVER_ERROR') AS server_error_5xx,
    COUNT(*) FILTER (WHERE outcome = 'TIMEOUT') AS timeout_count,
    PERCENTILE_CONT(0.50) WITHIN GROUP (ORDER BY duration_ms)::INTEGER AS p50_duration_ms,
    PERCENTILE_CONT(0.95) WITHIN GROUP (ORDER BY duration_ms)::INTEGER AS p95_duration_ms,
    PERCENTILE_CONT(0.99) WITHIN GROUP (ORDER BY duration_ms)::INTEGER AS p99_duration_ms
FROM ops.request_log
WHERE occurred_at >= '2026-09-05 10:00:00+00' AND occurred_at < '2026-09-05 11:00:00+00'
GROUP BY date_trunc('hour', occurred_at), component, route_template, COALESCE(error_category, 'NONE');

-- Query 2: Active error case lookup by component (Action List & PostgresErrorCaseRepositoryAdapter)
\echo '### query2_active_error_cases'
EXPLAIN (ANALYZE, BUFFERS)
SELECT id, fingerprint, source, component, error_code, severity, status, occurrence_count, first_seen_at, last_seen_at
FROM ops.error_case
WHERE component = 'api-gateway' AND status NOT IN ('RESOLVED', 'WONT_FIX')
ORDER BY last_seen_at DESC;

-- Query 3: 24h multi-day time range scan (BRIN index & Partition Pruning on ops.request_log)
\echo '### query3_range_scan_24h'
EXPLAIN (ANALYZE, BUFFERS)
SELECT component, outcome, COUNT(*), AVG(duration_ms)
FROM ops.request_log
WHERE occurred_at >= '2026-09-10 00:00:00+00' AND occurred_at < '2026-09-11 00:00:00+00'
GROUP BY component, outcome;

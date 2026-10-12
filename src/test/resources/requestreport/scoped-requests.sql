-- Integration fixture only: load into a fresh, isolated PostgreSQL database.
UPDATE authz.user_role_assignment SET scope_node = 'vn.xanh_ha_noi', scope_mode = 'SELF_ONLY' WHERE user_account_id = 7002;
UPDATE authz.user_role_assignment SET scope_node = 'vn.xanh_ha_noi', scope_mode = 'SELF_AND_CHILDREN' WHERE user_account_id = 7005;
INSERT INTO ops.request_log(occurred_at, country_code, tenant_path, request_id, http_method,
    route_template, http_status, duration_ms, outcome, component, error_category, error_code)
SELECT TIMESTAMPTZ '2026-09-22 02:00:00+07' + seconds * INTERVAL '1 second', split_part(path, '.', 1),
    path::ltree, md5(path || seconds::text || component || route)::uuid, 'GET', route, status, duration,
    outcome, component, category, code
FROM (VALUES
    ('vn.xanh_ha_noi', 0, 'fleet', '/vehicles', 200, 10, 'SUCCESS', NULL, NULL),
    ('vn.xanh_ha_noi', 60, 'fleet', '/vehicles', 500, 20, 'SERVER_ERROR', 'INFRA', 'DOWN'),
    ('vn.xanh_ha_noi', 120, 'fleet', '/vehicles', 0, 101, 'TIMEOUT', NULL, NULL),
    ('vn.xanh_ha_noi.cau_giay', 180, 'fleet', '/vehicles', 400, 30, 'CLIENT_ERROR', 'VALIDATION', 'BAD'),
    ('vn.xanh_ha_noi.cau_giay', 240, 'fleet', '/vehicles', 200, 40, 'SUCCESS', NULL, NULL),
    ('vn.xanh_ha_noi.cau_giay', 300, 'fleet', '/vehicles', 400, 60, 'CLIENT_ERROR', 'VALIDATION', 'BAD'),
    ('vn.xanh_ha_noi', 3600, 'fleet', '/vehicles', 200, 50, 'SUCCESS', NULL, NULL),
    ('vn.xanh_ha_noi', 600, 'gateway', '/health', 200, 777, 'SUCCESS', NULL, NULL),
    ('vn.xanh_ha_noi_other', 60, 'fleet', '/vehicles', 500, 99999, 'SERVER_ERROR', 'INFRA', 'OUTSIDE'),
    ('us.company', 60, 'fleet', '/vehicles', 500, 99999, 'SERVER_ERROR', 'INFRA', 'OUTSIDE'),
    ('vn.xanh_ha_noi', -1, 'fleet', '/vehicles', 500, 99999, 'SERVER_ERROR', 'INFRA', 'BEFORE'),
    ('vn.xanh_ha_noi', 7200, 'fleet', '/vehicles', 500, 99999, 'SERVER_ERROR', 'INFRA', 'AFTER')
) AS sample(path, seconds, component, route, status, duration, outcome, category, code);

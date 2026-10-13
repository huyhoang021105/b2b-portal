-- Integration fixture only: load into a fresh, isolated PostgreSQL database.
UPDATE authz.user_role_assignment SET scope_node='vn.xanh_ha_noi', scope_mode='SELF_ONLY' WHERE user_account_id=7002;
UPDATE authz.user_role_assignment SET scope_node='vn.xanh_ha_noi', scope_mode='SELF_AND_CHILDREN' WHERE user_account_id=7005;

INSERT INTO ops.error_case(id, fingerprint, source, component, error_category, error_code, title,
    severity, status, tenant_path, assignee_user_id, first_seen_at, last_seen_at, due_at,
    resolved_at, resolved_by, resolution_note)
SELECT id, md5(id), 'TEST', 'action-fixture', 'INFRA', 'CASE', 'Case ' || id, severity, status, path::ltree,
    assignee, '2026-10-12 00:00:00+00'::timestamptz, ('2026-10-12 ' || seen || '+00')::timestamptz,
    CASE WHEN due IS NULL THEN NULL ELSE ('2026-10-12 ' || due || '+00')::timestamptz END,
    CASE WHEN status IN ('RESOLVED','WONT_FIX') THEN '2026-10-12 15:00:00+00'::timestamptz END,
    CASE WHEN status IN ('RESOLVED','WONT_FIX') THEN 'operator' END,
    CASE WHEN status IN ('RESOLVED','WONT_FIX') THEN E'done, "checked"\nreview' END
FROM (VALUES
    ('case-a','vn.xanh_ha_noi','NEW','P1','alice','12:00:00.123456','10:00:00'),
    ('case-b','vn.xanh_ha_noi','ACKNOWLEDGED','P2','alice','12:00:00.123456',NULL),
    ('case-c','vn.xanh_ha_noi','IN_PROGRESS','P1',NULL,'11:00:00','08:00:00'),
    ('case-d','vn.xanh_ha_noi','REOPENED','P3','bob','10:00:00','10:00:00'),
    ('case-e','vn.xanh_ha_noi','RESOLVED','P1','alice','13:00:00','09:00:00'),
    ('case-f','vn.xanh_ha_noi','WONT_FIX','P2',NULL,'14:00:00',NULL),
    ('case-g','vn.xanh_ha_noi.cau_giay','NEW','P1','alice','12:00:00.123456','10:00:00'),
    ('case-h','vn.xanh_ha_noi_other','NEW','P1','alice','23:00:00','07:00:00'),
    ('case-i','us.company','NEW','P1','alice','23:00:00','07:00:00'),
    ('case-j',NULL,'NEW','P1','alice','23:00:00','07:00:00'),
    ('case-k','vn.xanh_ha_noi','NEW','P2',NULL,'09:00:00',NULL)
) AS fixture(id,path,status,severity,assignee,seen,due);

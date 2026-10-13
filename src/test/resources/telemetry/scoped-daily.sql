-- Integration fixture only: load into a fresh, isolated PostgreSQL database.
UPDATE authz.user_role_assignment SET scope_node='vn.xanh_ha_noi', scope_mode='SELF_ONLY' WHERE user_account_id=7002;
UPDATE authz.user_role_assignment SET scope_node='vn.xanh_ha_noi', scope_mode='SELF_AND_CHILDREN' WHERE user_account_id=7005;
INSERT INTO identity.tenant(id,country_code,tenant_path,parent_tenant_id,biz_type_id,org_unit_type,display_name) VALUES
    (8100,'vn','vn.xanh_ha_noi_other',1,'FLEET','REGION','Other'),
    (8101,'us','us',NULL,'HQ',NULL,'US'), (8102,'us','us.company',8101,'FLEET','REGION','US company');
INSERT INTO rpt.vehicle_daily_snapshot(snapshot_date,vehicle_id,country_code,owning_tenant_path,owning_tenant_id,
    vin,license_plate,status,has_active_driver,unassigned_days,is_new,status_changed)
SELECT '2026-09-22'::date, 4000000000 + f.n, t.country_code, t.tenant_path, t.id,
    'VIN-' || f.n, NULL, 'OPERATIONAL', false, 0, false, false
FROM (VALUES (1,2),(2,2),(3,2),(4,2),(5,2),(6,2),(7,3),(8,3),(9,8100),(10,8102)) AS f(n,tenant)
JOIN identity.tenant t ON t.id=f.tenant;
INSERT INTO rpt.telemetry_daily_snapshot(snapshot_date,vehicle_id,revision,owning_tenant_path,data_status,
    odo_end_km,soh_pct_last,cell_temp_max_c,silent_hours,job_run_id)
SELECT '2026-09-22'::date, 4000000000 + n, rev, path::ltree, status, NULL, soh, temp, 1.5, md5(n || ':' || rev)::uuid
FROM (VALUES
    (1,1,'vn.xanh_ha_noi','COMPLETE',99,20), (1,2,'vn.xanh_ha_noi','COMPLETE',70,60),
    (3,1,'vn.xanh_ha_noi','PARTIAL',NULL,NULL), (4,1,'vn.xanh_ha_noi','MISSING',NULL,NULL),
    (5,1,'vn.xanh_ha_noi','NO_DATA',90,55),
    (6,1,'vn.xanh_ha_noi','COMPLETE',10,80), (6,2,'us.company','COMPLETE',1,90),
    (7,1,'vn.xanh_ha_noi.cau_giay','COMPLETE',80,55),
    (9,1,'vn.xanh_ha_noi_other','COMPLETE',1,99), (10,1,'us.company','COMPLETE',1,90),
    (99,1,'vn.xanh_ha_noi','COMPLETE',1,99)
) AS f(n,rev,path,status,soh,temp);
-- Previous-day telemetry must not fill today's gap.
INSERT INTO rpt.telemetry_daily_snapshot(snapshot_date,vehicle_id,revision,owning_tenant_path,data_status,soh_pct_last)
VALUES ('2026-09-21',4000000002,1,'vn.xanh_ha_noi','COMPLETE',100);

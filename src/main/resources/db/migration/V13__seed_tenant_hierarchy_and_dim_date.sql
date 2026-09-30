-- V13__seed_tenant_hierarchy_and_dim_date.sql
-- Seeds fixed 7-node tenant tree (Decision 007 §5) and dim_date for year 2026 (Decision 006 §3)

-- 1. Seed identity biz_type and organization
INSERT INTO identity.biz_type (id, tier, display_name) VALUES 
    ('HQ', 'SYSTEM', 'HQ'), 
    ('FLEET', 'BUSINESS', 'Fleet') 
ON CONFLICT (id) DO NOTHING;

INSERT INTO identity.organization (id, country_code, slug, display_name) VALUES 
    (11, 'vn', 'xanh-ha-noi', 'DNVT Xanh Ha Noi'), 
    (12, 'vn', 'gsm-sai-gon', 'DNVT GSM Sai Gon')
ON CONFLICT (id) DO NOTHING;

-- 2. Seed identity.tenant 7-node tree
INSERT INTO identity.tenant (id, country_code, tenant_path, parent_tenant_id, biz_type_id, org_unit_type, display_name, organization_id) VALUES
    (1, 'vn', 'vn',                       NULL, 'HQ',    NULL,     'Viet Nam',    NULL),
    (2, 'vn', 'vn.xanh_ha_noi',           1,    'FLEET', 'REGION', 'Xanh Ha Noi', 11),
    (3, 'vn', 'vn.xanh_ha_noi.cau_giay',  2,    'FLEET', 'BRANCH', 'Cau Giay',    11),
    (4, 'vn', 'vn.xanh_ha_noi.long_bien', 2,    'FLEET', 'BRANCH', 'Long Bien',   11),
    (5, 'vn', 'vn.gsm_sai_gon',           1,    'FLEET', 'REGION', 'GSM Sai Gon', 12),
    (6, 'vn', 'vn.gsm_sai_gon.quan_1',    5,    'FLEET', 'BRANCH', 'Quan 1',      12),
    (7, 'vn', 'vn.gsm_sai_gon.quan_7',    5,    'FLEET', 'BRANCH', 'Quan 7',      12)
ON CONFLICT (id) DO NOTHING;

-- 3. Populate rpt.dim_tenant from identity.tenant (SCD Type 1)
INSERT INTO rpt.dim_tenant (tenant_id, tenant_path, country_code, organization_id, org_unit_type, display_name, parent_tenant_id)
SELECT id, tenant_path, country_code, organization_id, org_unit_type, display_name, parent_tenant_id
FROM identity.tenant
ON CONFLICT (tenant_id) DO UPDATE SET
    tenant_path = EXCLUDED.tenant_path,
    country_code = EXCLUDED.country_code,
    organization_id = EXCLUDED.organization_id,
    org_unit_type = EXCLUDED.org_unit_type,
    display_name = EXCLUDED.display_name,
    parent_tenant_id = EXCLUDED.parent_tenant_id;

-- 4. Populate rpt.dim_date for the entire year 2026
INSERT INTO rpt.dim_date (date_actual, year, month, day, iso_week, day_of_week, is_weekend)
SELECT 
    d::date,
    EXTRACT(YEAR FROM d)::INTEGER,
    EXTRACT(MONTH FROM d)::SMALLINT,
    EXTRACT(DAY FROM d)::SMALLINT,
    EXTRACT(WEEK FROM d)::SMALLINT,
    EXTRACT(ISODOW FROM d)::SMALLINT,
    EXTRACT(ISODOW FROM d) IN (6, 7)
FROM generate_series('2026-01-01'::date, '2026-12-31'::date, '1 day'::interval) d
ON CONFLICT (date_actual) DO NOTHING;

-- V3__rpt_fleet_snapshots.sql
-- Creates shared dimension tables (dim_tenant, dim_date) and fleet snapshot/rollup tables for J1

-- ============================================================================
-- 1. DIMENSION TABLES (Dùng chung & nạp dữ liệu chiều phân tích)
-- ============================================================================

-- Bảng thứ nguyên tenant (SCD Loại 1 - Refresh mỗi lần chạy job)
CREATE TABLE IF NOT EXISTS rpt.dim_tenant (
    tenant_id          BIGINT PRIMARY KEY,
    tenant_path        ltree NOT NULL,
    country_code       TEXT NOT NULL,
    organization_id    BIGINT,
    -- Nullable + cùng enum check với identity.tenant.org_unit_type: node HQ
    -- (biz_type_id = 'HQ') bắt buộc org_unit_type NULL ở schema nguồn
    -- (tenant_org_unit_type_consistency, V1__source_schemas.sql), nên cột
    -- này không được NOT NULL — nếu không job refresh sẽ vỡ khi insert node gốc.
    org_unit_type      TEXT
        CONSTRAINT dim_tenant_org_unit_type_check
            CHECK (org_unit_type IS NULL OR org_unit_type IN ('REGION', 'BRANCH', 'DEPARTMENT')),
    display_name       TEXT NOT NULL,
    parent_tenant_id   BIGINT,
    created_at         TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at         TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX IF NOT EXISTS idx_dim_tenant_path_gist
    ON rpt.dim_tenant USING gist (tenant_path);

-- SCD loại 1 refresh bằng UPSERT — không có trigger này thì updated_at đứng
-- yên mãi từ lần insert đầu, vì (khác các bảng ở V1) bảng rpt.* không tự có
-- ops.touch_updated_at() gắn sẵn.
CREATE TRIGGER trg_dim_tenant_touch
    BEFORE UPDATE
    ON rpt.dim_tenant
    FOR EACH ROW
EXECUTE PROCEDURE ops.touch_updated_at();

-- Bảng thứ nguyên ngày (Dùng chung cho cả J1 snapshot và J2 telemetry rollup)
CREATE TABLE IF NOT EXISTS rpt.dim_date (
    date_actual        DATE PRIMARY KEY,
    year               INTEGER NOT NULL,
    month              SMALLINT NOT NULL,
    day                SMALLINT NOT NULL,
    iso_week           SMALLINT NOT NULL,
    day_of_week        SMALLINT NOT NULL,
    is_weekend         BOOLEAN NOT NULL
);

-- ============================================================================
-- 2. FLEET SNAPSHOT & ROLLUP TABLES
-- ============================================================================

-- Bảng chụp ảnh trạng thái từng xe hằng ngày (Periodic Snapshot Fact Table)
CREATE TABLE IF NOT EXISTS rpt.vehicle_daily_snapshot (
    snapshot_date       DATE NOT NULL,
    -- Không FK sang biz.vehicle(id): biz.vehicle không có deleted_at (xoá
    -- cứng), nếu FK ở đây thì Postgres sẽ chặn DELETE khi xe đã có snapshot
    -- lịch sử — vỡ đúng yêu cầu "xe xoá giữa kỳ vẫn còn trong snapshot ngày
    -- xoá" (tuần 4). vehicle_id chỉ là khóa tham chiếu, không ràng buộc cứng,
    -- giống cách driver_id không FK vì cùng lý do.
    vehicle_id          BIGINT NOT NULL,
    owning_tenant_id    BIGINT NOT NULL REFERENCES identity.tenant(id),
    owning_tenant_path  ltree NOT NULL,
    status              TEXT NOT NULL
        CONSTRAINT vehicle_daily_snapshot_status_check
            CHECK (status IN ('OPERATIONAL', 'MAINTENANCE', 'RETIRED')),
    vin                 TEXT NOT NULL,
    license_plate       TEXT,
    driver_id           BIGINT,
    unassigned_days     INTEGER NOT NULL DEFAULT 0,
    -- Nullable, khớp biz.vehicle.sync_status (nullable ở schema nguồn) — xe
    -- chưa từng đồng bộ OneProfile có sync_status = NULL, NOT NULL ở đây sẽ
    -- làm insert vỡ ràng buộc cho đúng những xe đó.
    sync_status         TEXT
        CONSTRAINT vehicle_daily_snapshot_sync_status_check
            CHECK (sync_status IS NULL OR sync_status IN ('LINKED', 'RELATED_ONLY', 'CONFLICT', 'DETACHED')),
    created_at          TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at          TIMESTAMPTZ NOT NULL DEFAULT now(),

    -- KHÓA 1: Mỗi xe trong một ngày chỉ có DUY NHẤT 1 bản ghi snapshot
    PRIMARY KEY (snapshot_date, vehicle_id)
);

CREATE INDEX IF NOT EXISTS idx_vehicle_daily_snapshot_tenant_path_gist
    ON rpt.vehicle_daily_snapshot USING gist (owning_tenant_path);

CREATE INDEX IF NOT EXISTS idx_vehicle_daily_snapshot_status
    ON rpt.vehicle_daily_snapshot (snapshot_date, status);

-- Bảng tổng hợp số liệu đội xe theo từng nút cây tổ chức hằng ngày (Rollup Fact Table)
CREATE TABLE IF NOT EXISTS rpt.fleet_daily_rollup (
    snapshot_date           DATE NOT NULL,
    scope_path              ltree NOT NULL,
    total_vehicles          INTEGER NOT NULL DEFAULT 0,
    operational_vehicles    INTEGER NOT NULL DEFAULT 0,
    maintenance_vehicles    INTEGER NOT NULL DEFAULT 0,
    retired_vehicles        INTEGER NOT NULL DEFAULT 0,
    assigned_vehicles       INTEGER NOT NULL DEFAULT 0,
    unassigned_vehicles     INTEGER NOT NULL DEFAULT 0,
    unassigned_over_7d      INTEGER NOT NULL DEFAULT 0,
    active_rate             NUMERIC(5, 4),
    created_at              TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at              TIMESTAMPTZ NOT NULL DEFAULT now(),

    -- KHÓA 2: Mỗi nút cây tổ chức trong một ngày chỉ có DUY NHẤT 1 bản ghi rollup
    PRIMARY KEY (snapshot_date, scope_path)
);

CREATE INDEX IF NOT EXISTS idx_fleet_daily_rollup_scope_gist
    ON rpt.fleet_daily_rollup USING gist (scope_path);

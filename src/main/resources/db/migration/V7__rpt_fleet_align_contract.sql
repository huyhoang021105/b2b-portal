-- V7__rpt_fleet_align_contract.sql
-- Recreates J1 fleet snapshot/rollup tables so column names and set match the reporting contract
-- (V3 is merged and must not be edited). dim_tenant / dim_date from V3 are kept unchanged.
-- Rationale and column mapping: docs/decisions/005-align-rpt-tables-with-contract.md

-- ============================================================================
-- 0. GUARD: chỉ DROP + CREATE khi bảng còn rỗng
-- ============================================================================

-- Khoá trước khi kiểm tra để không job nào ghi chen giữa EXISTS và DROP. Bảng
-- đã có dữ liệu thì dừng hẳn, phải viết migration ALTER để giữ dữ liệu.
LOCK TABLE rpt.vehicle_daily_snapshot, rpt.fleet_daily_rollup IN ACCESS EXCLUSIVE MODE;

DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM rpt.vehicle_daily_snapshot)
        OR EXISTS (SELECT 1 FROM rpt.fleet_daily_rollup) THEN
        RAISE EXCEPTION 'V7 aborted: rpt fleet tables already contain data, use an ALTER-based migration instead';
    END IF;
END $$;

-- Không dùng CASCADE: nếu có object nào phụ thuộc thì migration phải lỗi rõ ràng.
DROP TABLE rpt.fleet_daily_rollup;
DROP TABLE rpt.vehicle_daily_snapshot;

-- ============================================================================
-- 1. rpt.vehicle_daily_snapshot — Grain: (snapshot_date, vehicle_id)
-- ============================================================================

CREATE TABLE rpt.vehicle_daily_snapshot (
    -- Cột theo contract
    snapshot_date       DATE NOT NULL,
    -- Không FK sang biz.vehicle(id): xe bị xoá cứng ở nguồn nhưng vẫn phải còn
    -- trong snapshot lịch sử (giữ nguyên quyết định của V3).
    vehicle_id          BIGINT NOT NULL,
    country_code        TEXT NOT NULL,
    organization_id     BIGINT,
    owning_tenant_path  ltree NOT NULL,
    -- biz.vehicle không có cột branch: job suy ra từ tổ tiên org_unit_type = 'BRANCH'
    -- của owning_tenant_path; NULL khi xe gắn trực tiếp vào node không thuộc branch nào.
    branch_path         ltree,
    vin                 TEXT NOT NULL,
    license_plate       TEXT,
    model_code          TEXT,
    -- Tên organization TẠI THỜI ĐIỂM snapshot (denormalize), không join lại khi đọc.
    org_display_name    TEXT,
    status              TEXT NOT NULL
        CONSTRAINT vehicle_daily_snapshot_status_check
            CHECK (status IN ('OPERATIONAL', 'MAINTENANCE', 'RETIRED')),
    status_reason       TEXT,
    lock_state          TEXT
        CONSTRAINT vehicle_daily_snapshot_lock_state_check
            CHECK (lock_state IS NULL OR lock_state IN ('LOCKED', 'UNLOCKED', 'UNKNOWN')),
    has_active_driver   BOOLEAN NOT NULL,
    driver_id           BIGINT,
    -- Tên driver tại thời điểm snapshot (denormalize).
    driver_display      TEXT,
    unassigned_days     INTEGER NOT NULL
        CONSTRAINT vehicle_daily_snapshot_unassigned_days_check
            CHECK (unassigned_days >= 0),
    is_new              BOOLEAN NOT NULL,
    status_changed      BOOLEAN NOT NULL,

    -- Cột bổ sung ngoài contract (được phép thêm, xem decision 005)
    owning_tenant_id    BIGINT NOT NULL REFERENCES identity.tenant(id),
    -- Nullable, khớp biz.vehicle.sync_status ở nguồn (giữ từ V3).
    sync_status         TEXT
        CONSTRAINT vehicle_daily_snapshot_sync_status_check
            CHECK (sync_status IS NULL OR sync_status IN ('LINKED', 'RELATED_ONLY', 'CONFLICT', 'DETACHED')),
    -- Lineage: dòng này do lần chạy job nào sinh ra. Cố ý KHÔNG FK sang
    -- ops.job_run_log: log job được dọn theo retention, snapshot thì giữ lâu dài.
    job_run_id          UUID,
    created_at          TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at          TIMESTAMPTZ NOT NULL DEFAULT now(),

    PRIMARY KEY (snapshot_date, vehicle_id),

    -- Bất biến: có driver <=> driver_id có giá trị. Job ghi sai sẽ bị DB chặn.
    CONSTRAINT vehicle_daily_snapshot_driver_consistency
        CHECK (has_active_driver = (driver_id IS NOT NULL))
);

CREATE INDEX idx_vehicle_daily_snapshot_tenant_path_gist
    ON rpt.vehicle_daily_snapshot USING gist (owning_tenant_path);

CREATE INDEX idx_vehicle_daily_snapshot_status
    ON rpt.vehicle_daily_snapshot (snapshot_date, status);

-- ============================================================================
-- 2. rpt.fleet_daily_rollup — Grain: (snapshot_date, scope_path)
-- ============================================================================

-- Tỷ lệ (active_rate ở V3) bỏ khỏi bảng: không có trong contract, tính ở tầng
-- API bằng BigDecimal và trả null khi mẫu số = 0.
-- Các cột đếm cố ý KHÔNG có DEFAULT: job luôn ghi đủ mọi cột, nên INSERT thiếu
-- cột phải lỗi ngay thay vì âm thầm thành 0 và vẫn qua được các CHECK.
CREATE TABLE rpt.fleet_daily_rollup (
    snapshot_date       DATE NOT NULL,
    scope_path          ltree NOT NULL,
    total_vehicles      INTEGER NOT NULL,
    operational_count   INTEGER NOT NULL,
    maintenance_count   INTEGER NOT NULL,
    retired_count       INTEGER NOT NULL,
    assigned_count      INTEGER NOT NULL,
    unassigned_count    INTEGER NOT NULL,
    unassigned_over_7d  INTEGER NOT NULL,
    -- added/removed là chênh lệch TẬP vehicle_id giữa snapshot D và D-1 (hoặc D-7),
    -- không đọc lại bảng nguồn. NULL = không có snapshot mốc D-1 (hoặc D-7) để so,
    -- ví dụ ngày đầu tiên hoặc ngày mốc chưa được chạy. Không ghi 0 trong trường
    -- hợp này: 0 nghĩa là "có so và không có biến động", NULL nghĩa là "chưa biết".
    added_1d            INTEGER,
    removed_1d          INTEGER,
    added_7d            INTEGER,
    removed_7d          INTEGER,
    -- Nhóm driver đọc từ bảng nguồn tại lúc chạy job (snapshot xe chỉ chứa driver
    -- đang gắn xe). Trạng thái driver ở nguồn không có lịch sử, nên nhóm này
    -- KHÔNG tái tạo chính xác được khi backfill ngày cũ (decision 005).
    total_drivers       INTEGER NOT NULL,
    drivers_active      INTEGER NOT NULL,
    drivers_unassigned  INTEGER NOT NULL,

    -- Cột bổ sung ngoài contract
    -- Không FK sang ops.job_run_log, cùng lý do ở vehicle_daily_snapshot.
    job_run_id          UUID,
    created_at          TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at          TIMESTAMPTZ NOT NULL DEFAULT now(),

    PRIMARY KEY (snapshot_date, scope_path),

    -- Bất biến số học của rollup: job cộng lệch sẽ bị DB chặn ngay khi ghi.
    CONSTRAINT fleet_daily_rollup_non_negative
        CHECK (LEAST(total_vehicles, operational_count, maintenance_count, retired_count,
                     assigned_count, unassigned_count, unassigned_over_7d,
                     added_1d, removed_1d, added_7d, removed_7d,
                     total_drivers, drivers_active, drivers_unassigned) >= 0),
    CONSTRAINT fleet_daily_rollup_status_sum
        CHECK (total_vehicles = operational_count + maintenance_count + retired_count),
    CONSTRAINT fleet_daily_rollup_assignment_sum
        CHECK (total_vehicles = assigned_count + unassigned_count),
    CONSTRAINT fleet_daily_rollup_unassigned_over_7d_bound
        CHECK (unassigned_over_7d <= unassigned_count),
    CONSTRAINT fleet_daily_rollup_driver_bounds
        CHECK (drivers_active <= total_drivers AND drivers_unassigned <= total_drivers)
);

CREATE INDEX idx_fleet_daily_rollup_scope_gist
    ON rpt.fleet_daily_rollup USING gist (scope_path);

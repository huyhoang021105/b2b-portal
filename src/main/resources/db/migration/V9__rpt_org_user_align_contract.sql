-- V9__rpt_org_user_align_contract.sql
-- Recreates J1 org/user snapshot tables so column names and set match the reporting contract
-- (V5 is merged and must not be edited).
-- Rationale and column mapping: docs/decisions/005-align-rpt-tables-with-contract.md

-- ============================================================================
-- 0. GUARD: chỉ DROP + CREATE khi bảng còn rỗng
-- ============================================================================

-- Khoá trước khi kiểm tra để không job nào ghi chen giữa EXISTS và DROP (xem V7).
LOCK TABLE rpt.org_daily_snapshot, rpt.user_daily_snapshot IN ACCESS EXCLUSIVE MODE;

DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM rpt.org_daily_snapshot)
        OR EXISTS (SELECT 1 FROM rpt.user_daily_snapshot) THEN
        RAISE EXCEPTION 'V9 aborted: rpt org/user tables already contain data, use an ALTER-based migration instead';
    END IF;
END $$;

DROP TABLE rpt.user_daily_snapshot;
DROP TABLE rpt.org_daily_snapshot;

-- ============================================================================
-- 1. rpt.org_daily_snapshot — Grain: (snapshot_date, organization_id)
-- ============================================================================

CREATE TABLE rpt.org_daily_snapshot (
    -- Cột theo contract
    snapshot_date           DATE NOT NULL,
    -- Giữ FK như V5: organization ở nguồn xoá mềm (active = false), giả định
    -- chưa xác nhận 100% (decision 005, mục Câu hỏi mở).
    organization_id         BIGINT NOT NULL REFERENCES identity.organization(id),
    country_code            TEXT NOT NULL,
    display_name            TEXT NOT NULL,
    tax_code                TEXT,
    industry                TEXT,
    is_b2b                  BOOLEAN NOT NULL,
    org_active              BOOLEAN NOT NULL,
    -- Nullable: organization có thể chưa gắn tenant gốc nào.
    root_tenant_path        ltree,
    -- Các cột đếm cố ý KHÔNG có DEFAULT: INSERT thiếu cột phải lỗi ngay (xem V7).
    tenant_count            INTEGER NOT NULL,
    branch_count            INTEGER NOT NULL,
    vehicle_count           INTEGER NOT NULL,
    driver_count            INTEGER NOT NULL,
    user_count              INTEGER NOT NULL,
    active_user_count       INTEGER NOT NULL,
    never_logged_in_count   INTEGER NOT NULL,
    -- Nullable: identity.user_account không có last_login_at, nguồn chưa đủ để
    -- tính. Trả NULL thay vì suy diễn sai (decision 005, mục Câu hỏi mở).
    logged_in_7d_count      INTEGER,
    is_new                  BOOLEAN NOT NULL,

    -- Cột bổ sung ngoài contract
    -- Không FK sang ops.job_run_log: log job được dọn theo retention (xem V7).
    job_run_id              UUID,
    created_at              TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at              TIMESTAMPTZ NOT NULL DEFAULT now(),

    PRIMARY KEY (snapshot_date, organization_id),

    CONSTRAINT org_daily_snapshot_non_negative
        CHECK (LEAST(tenant_count, branch_count, vehicle_count, driver_count, user_count,
                     active_user_count, never_logged_in_count,
                     COALESCE(logged_in_7d_count, 0)) >= 0),
    CONSTRAINT org_daily_snapshot_user_bounds
        CHECK (active_user_count <= user_count
            AND never_logged_in_count <= user_count
            AND (logged_in_7d_count IS NULL OR logged_in_7d_count <= user_count)),
    CONSTRAINT org_daily_snapshot_branch_bound
        CHECK (branch_count <= tenant_count)
);

CREATE INDEX idx_org_daily_snapshot_root_tenant_path_gist
    ON rpt.org_daily_snapshot USING gist (root_tenant_path);

-- ============================================================================
-- 2. rpt.user_daily_snapshot — Grain: (snapshot_date, user_account_id)
-- ============================================================================

CREATE TABLE rpt.user_daily_snapshot (
    -- Cột theo contract
    snapshot_date       DATE NOT NULL,
    -- Giữ FK như V5: user_account ở nguồn xoá mềm (active = false).
    user_account_id     BIGINT NOT NULL REFERENCES identity.user_account(id),
    organization_id     BIGINT REFERENCES identity.organization(id),
    tenant_path         ltree,
    -- Chỉ lưu phần domain, không lưu email đầy đủ (PII). Job tách phần sau '@'.
    email_domain        TEXT,
    display_name        TEXT,
    account_active      BOOLEAN NOT NULL,
    -- Mảng role_code đang hiệu lực tại ngày snapshot, sắp xếp tăng dần để
    -- chạy lại cho cùng một giá trị. Không DEFAULT '{}': quên ghi cột thì phải
    -- lỗi, không được âm thầm thành "user không có role".
    role_codes          TEXT[] NOT NULL,
    first_login_at      TIMESTAMPTZ,
    -- Nullable: nguồn không có last_login_at (decision 005, mục Câu hỏi mở).
    last_login_at       TIMESTAMPTZ,
    days_since_login    INTEGER
        CONSTRAINT user_daily_snapshot_days_since_login_check
            CHECK (days_since_login IS NULL OR days_since_login >= 0),
    scope_mode          TEXT
        CONSTRAINT user_daily_snapshot_scope_mode_check
            CHECK (scope_mode IS NULL OR scope_mode IN ('SELF_ONLY', 'SELF_AND_CHILDREN', 'GLOBAL')),

    -- Cột bổ sung ngoài contract
    -- Giữ từ V5 (đổi tên status -> membership_status để không trùng nghĩa với
    -- account_active): identity.user_membership.status tại primary tenant ngày snapshot.
    membership_status   TEXT
        CONSTRAINT user_daily_snapshot_membership_status_check
            CHECK (membership_status IS NULL OR membership_status IN ('ACTIVE', 'SUSPENDED', 'EXPIRED')),
    -- Không FK sang ops.job_run_log (xem V7).
    job_run_id          UUID,
    created_at          TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at          TIMESTAMPTZ NOT NULL DEFAULT now(),

    PRIMARY KEY (snapshot_date, user_account_id)
);

CREATE INDEX idx_user_daily_snapshot_tenant_path_gist
    ON rpt.user_daily_snapshot USING gist (tenant_path);

CREATE INDEX idx_user_daily_snapshot_org
    ON rpt.user_daily_snapshot (snapshot_date, organization_id);

-- V5__rpt_org_user_snapshots.sql
-- Creates organization and user daily snapshot tables for J1 (depends on V1 identity schema)

-- ============================================================================
-- 3. ORGANIZATION & USER SNAPSHOT TABLES
-- ============================================================================

-- Bảng chụp ảnh tổng quan tổ chức/doanh nghiệp vận tải hằng ngày
CREATE TABLE IF NOT EXISTS rpt.org_daily_snapshot (
    snapshot_date       DATE NOT NULL,
    -- Giữ FK (khác vehicle_id): identity.organization có cột active boolean
    -- sẵn ở nguồn → cơ chế "xoá" tổ chức là đổi active=false (soft-delete),
    -- không phải DELETE cứng như biz.vehicle. Giả định chưa xác nhận 100%,
    -- xem docs/decisions/002-org-user-snapshot.md.
    organization_id     BIGINT NOT NULL REFERENCES identity.organization(id),
    country_code        TEXT NOT NULL,
    scope_path          ltree NOT NULL,
    display_name        TEXT NOT NULL,
    branch_count        INTEGER NOT NULL DEFAULT 0,
    user_count          INTEGER NOT NULL DEFAULT 0,
    active_user_count   INTEGER NOT NULL DEFAULT 0,
    active_user_rate    NUMERIC(5, 4),
    created_at          TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at          TIMESTAMPTZ NOT NULL DEFAULT now(),

    PRIMARY KEY (snapshot_date, organization_id)
);

CREATE INDEX IF NOT EXISTS idx_org_daily_snapshot_scope_gist
    ON rpt.org_daily_snapshot USING gist (scope_path);

-- Bảng chụp ảnh trạng thái người dùng hằng ngày
CREATE TABLE IF NOT EXISTS rpt.user_daily_snapshot (
    snapshot_date       DATE NOT NULL,
    -- Giữ FK (khác vehicle_id): identity.user_account có cột active boolean
    -- sẵn ở nguồn → cơ chế "xoá" tài khoản là đổi active=false (soft-delete),
    -- không phải DELETE cứng như biz.vehicle. Giả định chưa xác nhận 100%,
    -- xem docs/decisions/002-org-user-snapshot.md.
    user_id             BIGINT NOT NULL REFERENCES identity.user_account(id),
    organization_id     BIGINT REFERENCES identity.organization(id),
    tenant_id           BIGINT REFERENCES identity.tenant(id),
    scope_path          ltree NOT NULL,
    username            TEXT NOT NULL,
    -- Chỉ lưu phần domain (vd "gmail.com"), không lưu email đầy đủ: đúng bẫy
    -- đã cảnh báo ở "Mấy chỗ em dễ vấp nhất" (so-tay-j1.md) — lưu nguyên email
    -- vào bảng report là PII lọt log/report, chặn trần điểm mức 2
    -- (03-cach-cham-diem.md). Job tự tách phần sau '@' từ identity.user_account.email.
    email_domain        TEXT,
    -- Chốt nguồn: status phản ánh identity.user_membership.status (ACTIVE/
    -- SUSPENDED/EXPIRED) của membership hiệu lực tại primary_tenant_id ngày
    -- snapshot — KHÔNG phải identity.user_account.active (cột đó là boolean,
    -- không phải 3 trạng thái này). user_account không có cột status kiểu
    -- chữ nào cả. CHECK khớp đúng enum của user_membership ở V1.
    -- Case account bị vô hiệu hoá (active=false) nhưng membership vẫn ACTIVE:
    -- job tuần 3 tự quyết định ưu tiên, ghi decision riêng khi viết job.
    status              TEXT NOT NULL
        CONSTRAINT user_daily_snapshot_status_check
            CHECK (status IN ('ACTIVE', 'SUSPENDED', 'EXPIRED')),
    first_login_at      TIMESTAMPTZ,
    days_since_login    INTEGER,
    created_at          TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at          TIMESTAMPTZ NOT NULL DEFAULT now(),

    PRIMARY KEY (snapshot_date, user_id)
);

CREATE INDEX IF NOT EXISTS idx_user_daily_snapshot_scope_gist
    ON rpt.user_daily_snapshot USING gist (scope_path);

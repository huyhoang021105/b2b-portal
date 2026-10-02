-- V17__rpt_partition_vehicle_daily_snapshot.sql
-- rpt.vehicle_daily_snapshot becomes RANGE-partitioned by snapshot_date, one partition per month
-- (decision 008 D3). Every job and query filters on one day or a few days, so the planner only
-- scans the month(s) involved (partition pruning), and old months can later be detached/archived.
--
-- Postgres cannot turn an existing table into a partitioned one, so the table is recreated.
-- Unlike V7/V9 this does NOT require an empty table: the rows are copied into the new table in the
-- same transaction (Flyway runs each migration in one transaction), so nothing is lost on a DB
-- where the jobs already ran. Columns, constraints and indexes are exactly those of V7 + V11.
-- No other table references this one (no FK, no view), so it can be swapped.

-- Nobody writes between the copy and the swap.
LOCK TABLE rpt.vehicle_daily_snapshot IN ACCESS EXCLUSIVE MODE;

-- Keep the old table aside; free the names the new table and its indexes will use.
ALTER TABLE rpt.vehicle_daily_snapshot RENAME TO vehicle_daily_snapshot_unpartitioned;
ALTER TABLE rpt.vehicle_daily_snapshot_unpartitioned
    RENAME CONSTRAINT vehicle_daily_snapshot_pkey TO vehicle_daily_snapshot_unpartitioned_pkey;
DROP INDEX rpt.idx_vehicle_daily_snapshot_tenant_path_gist;
DROP INDEX rpt.idx_vehicle_daily_snapshot_status;
DROP INDEX rpt.idx_vehicle_daily_snapshot_date_path_gist;

CREATE TABLE rpt.vehicle_daily_snapshot (
    -- Cột theo contract (giữ nguyên V7)
    snapshot_date       DATE NOT NULL,
    -- Không FK sang biz.vehicle(id): xe bị xoá cứng ở nguồn nhưng vẫn phải còn
    -- trong snapshot lịch sử (giữ nguyên quyết định của V3).
    vehicle_id          BIGINT NOT NULL,
    country_code        TEXT NOT NULL,
    organization_id     BIGINT,
    owning_tenant_path  ltree NOT NULL,
    -- Tổ tiên gần nhất có org_unit_type = 'BRANCH'; NULL khi xe ở node trên mọi branch.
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

    -- Cột bổ sung ngoài contract (decision 005)
    owning_tenant_id    BIGINT NOT NULL REFERENCES identity.tenant(id),
    sync_status         TEXT
        CONSTRAINT vehicle_daily_snapshot_sync_status_check
            CHECK (sync_status IS NULL OR sync_status IN ('LINKED', 'RELATED_ONLY', 'CONFLICT', 'DETACHED')),
    -- Lineage, cố ý không FK sang ops.job_run_log (log được dọn theo retention).
    job_run_id          UUID,
    created_at          TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at          TIMESTAMPTZ NOT NULL DEFAULT now(),

    -- The partition key must be part of the primary key; (snapshot_date, vehicle_id) already is.
    PRIMARY KEY (snapshot_date, vehicle_id),

    CONSTRAINT vehicle_daily_snapshot_driver_consistency
        CHECK (has_active_driver = (driver_id IS NOT NULL))
) PARTITION BY RANGE (snapshot_date);

-- One partition per month, 2026-08 (first reporting month) to 2027-12. Creating the following months
-- ahead of time is a scheduled task for week 4. Anything outside (backfill before 2026-08, or a month
-- not created yet) lands in DEFAULT, so no insert ever fails for lack of a partition.
-- Trap for week 4: once DEFAULT holds rows of a month, CREATE TABLE ... PARTITION OF for that month
-- fails (the DEFAULT partition constraint would be violated). Create months ahead of time, or detach
-- DEFAULT, move those rows to the new partition, then attach DEFAULT again.
DO $$
DECLARE
    month_start DATE := DATE '2026-08-01';
BEGIN
    WHILE month_start < DATE '2028-01-01' LOOP
        EXECUTE format(
            'CREATE TABLE rpt.%I PARTITION OF rpt.vehicle_daily_snapshot FOR VALUES FROM (%L) TO (%L)',
            'vehicle_daily_snapshot_' || to_char(month_start, '"y"YYYY"m"MM'),
            month_start, (month_start + INTERVAL '1 month')::date);
        month_start := (month_start + INTERVAL '1 month')::date;
    END LOOP;
END $$;

CREATE TABLE rpt.vehicle_daily_snapshot_default PARTITION OF rpt.vehicle_daily_snapshot DEFAULT;

INSERT INTO rpt.vehicle_daily_snapshot (
    snapshot_date, vehicle_id, country_code, organization_id, owning_tenant_path, branch_path, vin,
    license_plate, model_code, org_display_name, status, status_reason, lock_state, has_active_driver,
    driver_id, driver_display, unassigned_days, is_new, status_changed, owning_tenant_id, sync_status,
    job_run_id, created_at, updated_at)
SELECT snapshot_date, vehicle_id, country_code, organization_id, owning_tenant_path, branch_path, vin,
       license_plate, model_code, org_display_name, status, status_reason, lock_state, has_active_driver,
       driver_id, driver_display, unassigned_days, is_new, status_changed, owning_tenant_id, sync_status,
       job_run_id, created_at, updated_at
FROM rpt.vehicle_daily_snapshot_unpartitioned;

DROP TABLE rpt.vehicle_daily_snapshot_unpartitioned;

-- Same indexes as V7 + V11, created on the parent: Postgres creates them on every partition,
-- including partitions attached later.
CREATE INDEX idx_vehicle_daily_snapshot_tenant_path_gist
    ON rpt.vehicle_daily_snapshot USING gist (owning_tenant_path);

CREATE INDEX idx_vehicle_daily_snapshot_status
    ON rpt.vehicle_daily_snapshot (snapshot_date, status);

CREATE INDEX idx_vehicle_daily_snapshot_date_path_gist
    ON rpt.vehicle_daily_snapshot USING gist (snapshot_date, owning_tenant_path);

ANALYZE rpt.vehicle_daily_snapshot;

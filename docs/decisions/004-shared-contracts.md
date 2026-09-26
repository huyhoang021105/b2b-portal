# 004 — Thống nhất hạ tầng chung và Flyway Migrations Tuần 2 (J1 & J2)

Thực hiện theo mục 6 của `chung/01-tong-quan-va-cach-lam-viec.md`, hai bạn J1 và J2 thống nhất các quyết định kỹ thuật dùng chung cho Tuần 2 dưới đây.

---

## 1. Chiến lược phân chia Flyway Migrations

Theo tiêu chí nghiệm thu Tuần 2: *"Flyway chạy từ DB trống, V1__source_schemas.sql, V2__job_run_log.sql"*:

1. **`V1__source_schemas.sql` (Chung):**
   - Khởi tạo extension `ltree`, các role ứng dụng, schema (`identity`, `authz`, `biz`, `ops`, `telemetry`, `rpt`), enum và trigger function stub `ops.touch_updated_at()`.
   - Nạp toàn bộ 5 schema nguồn với fix lỗi cú pháp Postgres 15 (`authz.sql:292` dùng `using (true);`).
   - Đảm bảo khi khởi chạy trên database trống, toàn bộ bảng nguồn sẵn sàng 100%.

2. **`V2__job_run_log.sql` (Chung):**
   - Tạo bảng nhật ký chạy job `ops.job_run_log`.

3. **Quy ước dải version migration tiếp theo:**
   - **J1 (Fleet & Org):** Sử dụng các số lẻ $\rightarrow$ `V3`, `V5`, `V7`, v.v.
     + `V3__rpt_fleet_snapshots.sql`
     + `V5__rpt_org_user_snapshots.sql`
   - **J2 (Error & Telemetry):** Sử dụng các số chẵn $\rightarrow$ `V4`, `V6`, `V8`, v.v.
     + `V4__ops_request_log_and_hourly_rollup.sql`
     + `V6__ops_error_case.sql`
     + `V8__rpt_telemetry_snapshot_and_rollup.sql`

---

## 2. Thiết kế bảng dùng chung `ops.job_run_log`

Khóa chính được thống nhất là **`run_id (UUID)`** thay vì `(job_name, run_date)` vì:
- Hỗ trợ các job chạy theo giờ (`target_hour` 0-23) của J2 (chạy 24 lần/ngày).
- Hỗ trợ chạy lại (re-run) nhiều lần trên cùng 1 ngày mà không bị lỗi `duplicate key`, đáp ứng tiêu chí Tuần 4 (*"Test chạy job 3 lần số liệu không đổi"*).
- Có cột `duration_ms`, `records_processed` và `metadata (JSONB)` để phục vụ đo lường và debug.

```sql
CREATE TABLE ops.job_run_log (
    run_id            UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    job_name          VARCHAR(100) NOT NULL,
    target_date       DATE NOT NULL,
    target_hour       SMALLINT,
    status            VARCHAR(20) NOT NULL,
    started_at        TIMESTAMPTZ NOT NULL DEFAULT now(),
    finished_at       TIMESTAMPTZ,
    duration_ms       BIGINT,
    records_processed INTEGER DEFAULT 0,
    error_message     TEXT,
    metadata          JSONB,
    created_at        TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT chk_job_run_log_status CHECK (status IN ('RUNNING', 'SUCCESS', 'FAILED')),
    CONSTRAINT chk_job_run_log_target_hour CHECK (target_hour IS NULL OR (target_hour >= 0 AND target_hour <= 23))
);

CREATE INDEX idx_job_run_log_lookup 
    ON ops.job_run_log (job_name, target_date, status);
```

---

## 3. Chuẩn hóa Hợp đồng Track Bản Tin `b2b-ingest` (`chung/06`)

Cả J1 và J2 cùng sử dụng chung endpoint nhận bản tin:
- **Endpoint:** `POST /api/v1/events`
- **JSON Envelope chuẩn:**
```json
{
  "event_id": "c6a2b8e1-5e82-4f3b-8519-9f79e2c4d810",
  "occurred_at": "2026-09-22T08:15:30Z",
  "event_type": "vehicle.state.changed | telemetry.ping | ops.error",
  "tenant_path": "vn.hanoi.caugiay",
  "payload": { ... }
}
```

- **Quy tắc xử lý:**
  - Idempotent upsert: `ON CONFLICT (event_id) DO NOTHING`.
  - **Chỉ trả về HTTP 200 sau khi DB đã commit thành công.**
  - Trả HTTP 422 khi validation thất bại, không ACK trước khi ghi DB.


# 008 — Các job theo ngày của J1 tuần 3

- **Trạng thái:** Đã chốt (J1), chờ J2 review phần D1, D2, D7
- **Ngày:** 2026-09-30
- **Căn cứ:** decision 006 mục 4 (định nghĩa chỉ số) và mục 6 (`ops.job_run_log`), decision 007 (bản tin `vehicle.state.changed`), `docs/plan-w3.md`

## Bối cảnh

Tuần 3 J1 phải viết các job biến dữ liệu mock (bản tin xe và bảng nguồn) thành 4 bảng `rpt.*`, khớp đáp án 30 ngày (2026-08-24 → 2026-09-22). Toàn bộ dữ liệu là mock, không có dữ liệu thật. Các quyết định dưới đây đóng những chỗ contract còn bỏ ngỏ.

## Quyết định

| # | Quyết định | Lý do |
|---|---|---|
| D1 | Snapshot xe đọc từ **`ops.ingest_event`**: lấy bản tin `vehicle.state.changed` cuối cùng có `occurred_at < (D+1) 00:00 +07:00`; trùng `occurred_at` thì `event_id` lớn hơn thắng | `biz.vehicle` không có lịch sử, không dựng lại được trạng thái ngày cũ (decision 006 mục 4, decision 007) |
| D2 | Driver, user, membership, role và log đăng nhập mock do **generator sinh**, nạp vào DB bằng **migration seed** (`ON CONFLICT DO NOTHING`), cùng cách J2 làm với V13 | Dữ liệu là mock; một cách seed duy nhất cho cả hai track |
| D3 | Partition `rpt.vehicle_daily_snapshot` theo tháng bằng **migration tạo lại bảng**, có guard "bảng còn rỗng" như V7/V9 | Postgres không chuyển được bảng thường sang bảng partition |
| D4 | `last_login_at` và `logged_in_7d_count` lấy từ `identity.audit_log` với `action = 'LOGIN'` | Nguồn không có cột `last_login_at`; generator sinh log đăng nhập |
| D5 | Job được gọi từ test, cộng một **runner chạy một lần khi khởi động**, bật bằng property (mặc định tắt) để có dữ liệu demo cho Grafana | Lập lịch tự động và endpoint thuộc tuần 4 |
| D6 | `total_drivers` = driver có hiệu lực tại D trong scope; `drivers_active` = trong số đó có `status = 'ACTIVE'`; `drivers_unassigned` = trong số đó không gắn xe nào trong snapshot D | Contract chưa định nghĩa; đáp án của generator tính theo đúng định nghĩa này |
| D7 | Số migration dùng **số trống kế tiếp** (V14 trở đi) và báo J2 trước khi merge | Tránh trùng số migration giữa hai track |

"Có hiệu lực tại D" (D6, và membership/role ở Phase 5) nghĩa là `effective_from < (D+1) 00:00 +07:00` và (`effective_until` là NULL hoặc `effective_until >= (D+1) 00:00 +07:00`), tức là còn hiệu lực ở cuối ngày D theo giờ Việt Nam.

## Hạ tầng chung cho mọi job (Phase 1)

- **`JobRunRecorder`** (port, `shared.application.port`) + **`PostgresJobRunRecorder`** (adapter): `start(jobName, date) → runId`, `succeed(runId, rows)`, `fail(runId, message)`.
  - Mỗi lệnh tự commit ngay (không nằm trong transaction của job), để job lỗi giữa chừng vẫn còn dòng `RUNNING`/`FAILED` trong log.
  - `succeed`/`fail` chỉ chuyển được dòng đang `RUNNING`; chuyển lần hai là lỗi lập trình và ném `IllegalStateException`.
  - Thông báo lỗi đi qua `JobFailureMessage.of(e)`: tên class của nguyên nhân gốc + **dòng đầu tiên** của message, tối đa 200 ký tự. Postgres để giá trị dữ liệu ở dòng `Detail:` phía sau, nên dòng này bị bỏ. Không ghi payload bản tin vào log.
- **`DimTenantRefreshService`** (`job_name = dim_tenant_refresh`): upsert `identity.tenant` → `rpt.dim_tenant` (SCD loại 1).
  - Chỉ ghi dòng thật sự khác (`IS DISTINCT FROM`), nên chạy lại không làm đổi `updated_at`. `records_processed` = số dòng được thêm hoặc sửa.
  - Không xoá dòng dim khi tenant biến mất ở nguồn: tenant ở nguồn xoá mềm (`active = false`), và snapshot cũ vẫn tham chiếu `tenant_id`.
- **`rpt.dim_date`** mở rộng ra 2020-01-01 → 2035-12-31 (V14). `iso_week` là tuần ISO 8601 (`EXTRACT(WEEK)`), nên 2021-01-01 thuộc tuần 53 và 2024-12-30 thuộc tuần 1; `year` vẫn là năm dương lịch.

## Hệ quả

- Job nào cũng ghi `ops.job_run_log` theo cùng một vòng đời `RUNNING → SUCCESS | FAILED`, nên rollup có thể kiểm "ngày mốc đã chạy thành công chưa" (decision 006 mục 6).
- D3 cần xoá và tạo lại bảng; theo CLAUDE.md phải được đồng ý trước. Đã được J1 đồng ý khi duyệt plan tuần 3.
- Migration seed (D2) không sửa được sau khi merge, nên phải chốt generator trước khi tạo migration.

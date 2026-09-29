# 005 — Đối chiếu bảng `rpt.*` của J1 với contract báo cáo

- **Trạng thái:** Đã chốt (J1), chờ J2 review
- **Ngày:** 2026-09-29
- **Phạm vi:** `rpt.vehicle_daily_snapshot`, `rpt.fleet_daily_rollup`, `rpt.org_daily_snapshot`, `rpt.user_daily_snapshot`
- **Nguồn contract:** tài liệu *"B2B Portal – Data model + sample data cho Intern Reporting"*, mục 1.3 (Fleet) và 2.3 (User / Organization)
- **Migration liên quan:** V3, V5 (bản đầu, đã merge nên không sửa) → V7, V9 (tạo lại bảng cho khớp contract)

## 1. Bối cảnh

V3 và V5 đặt tên cột theo ý mình (`operational_vehicles`, `user_id`, `scope_path` ở bảng org…) và thiếu gần nửa số cột contract yêu cầu. Migration đã merge thì không được sửa, nên V7 và V9 xoá rồi tạo lại bốn bảng. Hai migration này có guard: bảng đã có dữ liệu thì dừng, phải viết migration `ALTER` thay thế.

File này là bảng đối chiếu từng cột sau V7/V9. Cách đọc cột **Trạng thái**:

| Trạng thái | Nghĩa |
|---|---|
| Khớp | Cùng tên, cùng ý nghĩa với contract |
| Khớp (đổi tên từ V3/V5) | Bản đầu đặt tên khác, V7/V9 đã đổi về đúng tên contract |
| Thêm | Cột ngoài contract, được phép thêm, có lý do ghi bên cạnh |
| Thiếu | Contract có mà bảng không có |
| Lệch | Cùng ý nghĩa nhưng tên hoặc kiểu khác contract, chưa xử lý |

**Kết quả: 0 dòng "Thiếu", 0 dòng "Lệch".** Cả 65 cột của contract đều có trong bảng.

## 2. Quy ước chung cho cả bốn bảng

- **Kiểu ID.** Contract minh hoạ ID dạng chuỗi (`"0K8Z4M2Q7VH03"`), còn schema nguồn (`biz.vehicle.id`, `identity.organization.id`…) là `BIGINT`. Bảng `rpt.*` giữ `BIGINT` giống nguồn để join không phải ép kiểu. Chuỗi 13 ký tự trong sample là dạng hiển thị của cùng một số (Crockford base32, kiểu TSID). Nếu API cần trả dạng đó thì đổi ở tầng adapter, DB không đổi. Quy ước này áp dụng cho cả J2, xem decision 006 mục 5.
- **Kiểu path.** Mọi cột path (`owning_tenant_path`, `branch_path`, `scope_path`, `root_tenant_path`, `tenant_path`) là `ltree`, định dạng theo decision 006 mục 1.
- **Cột kỹ thuật thêm vào mọi bảng:**
  - `job_run_id UUID` là lineage: dòng này do lần chạy job nào ghi. Cố ý không FK sang `ops.job_run_log`, vì log job được dọn theo retention còn snapshot thì giữ lâu dài.
  - `created_at`, `updated_at` dùng để debug khi job chạy lại (upsert).
- **Khoá idempotency** đúng grain của contract, đặt ngay trong migration bằng `PRIMARY KEY`.

## 3. `rpt.vehicle_daily_snapshot` — grain `(snapshot_date, vehicle_id)`

| # | Cột contract | Cột V3 | Cột V7 | Kiểu V7 | Trạng thái | Ghi chú |
|---|---|---|---|---|---|---|
| 1 | `snapshot_date` | `snapshot_date` | `snapshot_date` | DATE NOT NULL | Khớp | PK (1) |
| 2 | `vehicle_id` | `vehicle_id` | `vehicle_id` | BIGINT NOT NULL | Khớp | PK (2). Không FK sang `biz.vehicle`: xe bị xoá cứng ở nguồn vẫn phải còn trong snapshot lịch sử |
| 3 | `country_code` | — | `country_code` | TEXT NOT NULL | Khớp | V3 thiếu, V7 bổ sung |
| 4 | `organization_id` | — | `organization_id` | BIGINT | Khớp | V3 thiếu. Nullable giống nguồn |
| 5 | `owning_tenant_path` | `owning_tenant_path` | `owning_tenant_path` | ltree NOT NULL | Khớp | Có GiST index |
| 6 | `branch_path` | — | `branch_path` | ltree | Khớp | V3 thiếu. `biz.vehicle` không có cột branch: job suy ra từ node tổ tiên có `org_unit_type = 'BRANCH'`, NULL nếu không có |
| 7 | `vin` | `vin` | `vin` | TEXT NOT NULL | Khớp | |
| 8 | `license_plate` | `license_plate` | `license_plate` | TEXT | Khớp | |
| 9 | `model_code` | — | `model_code` | TEXT | Khớp | V3 thiếu |
| 10 | `org_display_name` | — | `org_display_name` | TEXT | Khớp | V3 thiếu. Tên tại thời điểm snapshot (denormalize), không join lại khi đọc |
| 11 | `status` | `status` | `status` | TEXT NOT NULL + CHECK | Khớp | `OPERATIONAL`, `MAINTENANCE`, `RETIRED` |
| 12 | `status_reason` | — | `status_reason` | TEXT | Khớp | V3 thiếu |
| 13 | `lock_state` | — | `lock_state` | TEXT + CHECK | Khớp | V3 thiếu. `LOCKED`, `UNLOCKED`, `UNKNOWN` |
| 14 | `has_active_driver` | — | `has_active_driver` | BOOLEAN NOT NULL | Khớp | V3 thiếu. CHECK `has_active_driver = (driver_id IS NOT NULL)` |
| 15 | `driver_id` | `driver_id` | `driver_id` | BIGINT | Khớp | |
| 16 | `driver_display` | — | `driver_display` | TEXT | Khớp | V3 thiếu. Tên driver tại thời điểm snapshot |
| 17 | `unassigned_days` | `unassigned_days` | `unassigned_days` | INTEGER NOT NULL, ≥ 0 | Khớp | V3 có DEFAULT 0, V7 bỏ DEFAULT để job quên ghi thì lỗi ngay. Cách tính: decision 006 mục 4 |
| 18 | `is_new` | — | `is_new` | BOOLEAN NOT NULL | Khớp | V3 thiếu. Cách tính: decision 006 mục 4 |
| 19 | `status_changed` | — | `status_changed` | BOOLEAN NOT NULL | Khớp | V3 thiếu |
| + | — | `owning_tenant_id` | `owning_tenant_id` | BIGINT NOT NULL, FK `identity.tenant` | Thêm | Join sang `dim_tenant` bằng khoá số, không phải so path |
| + | — | `sync_status` | `sync_status` | TEXT + CHECK | Thêm | Có trong bản tin `vehicle.state.changed` (chung/06), giữ để lọc xe `CONFLICT` / `DETACHED` |
| + | — | `created_at`, `updated_at` | `job_run_id`, `created_at`, `updated_at` | | Thêm | Xem mục 2 |

## 4. `rpt.fleet_daily_rollup` — grain `(snapshot_date, scope_path)`

| # | Cột contract | Cột V3 | Cột V7 | Kiểu V7 | Trạng thái | Ghi chú |
|---|---|---|---|---|---|---|
| 1 | `snapshot_date` | `snapshot_date` | `snapshot_date` | DATE NOT NULL | Khớp | PK (1) |
| 2 | `scope_path` | `scope_path` | `scope_path` | ltree NOT NULL | Khớp | PK (2), có GiST index |
| 3 | `total_vehicles` | `total_vehicles` | `total_vehicles` | INTEGER NOT NULL | Khớp | CHECK = tổng 3 status = assigned + unassigned. Định nghĩa dùng chung với J2: decision 006 mục 5 |
| 4 | `operational_count` | `operational_vehicles` | `operational_count` | INTEGER NOT NULL | Khớp (đổi tên từ V3) | |
| 5 | `maintenance_count` | `maintenance_vehicles` | `maintenance_count` | INTEGER NOT NULL | Khớp (đổi tên từ V3) | |
| 6 | `retired_count` | `retired_vehicles` | `retired_count` | INTEGER NOT NULL | Khớp (đổi tên từ V3) | |
| 7 | `assigned_count` | `assigned_vehicles` | `assigned_count` | INTEGER NOT NULL | Khớp (đổi tên từ V3) | |
| 8 | `unassigned_count` | `unassigned_vehicles` | `unassigned_count` | INTEGER NOT NULL | Khớp (đổi tên từ V3) | |
| 9 | `unassigned_over_7d` | `unassigned_over_7d` | `unassigned_over_7d` | INTEGER NOT NULL | Khớp | CHECK ≤ `unassigned_count` |
| 10 | `added_1d` | — | `added_1d` | INTEGER | Khớp | V3 thiếu. NULL = không có snapshot D-1 để so, khác 0 |
| 11 | `removed_1d` | — | `removed_1d` | INTEGER | Khớp | V3 thiếu. Quy ước NULL như trên |
| 12 | `added_7d` | — | `added_7d` | INTEGER | Khớp | V3 thiếu. So với D-7 |
| 13 | `removed_7d` | — | `removed_7d` | INTEGER | Khớp | V3 thiếu. So với D-7 |
| 14 | `total_drivers` | — | `total_drivers` | INTEGER NOT NULL | Khớp | V3 thiếu. Xem câu hỏi mở Q1 |
| 15 | `drivers_active` | — | `drivers_active` | INTEGER NOT NULL | Khớp | V3 thiếu. Xem Q1 |
| 16 | `drivers_unassigned` | — | `drivers_unassigned` | INTEGER NOT NULL | Khớp | V3 thiếu. Xem Q1 |
| − | — | `active_rate` | (bỏ) | | Đã bỏ | Không có trong contract, tính được từ `operational_count / total_vehicles` lúc đọc |
| + | — | `created_at`, `updated_at` | `job_run_id`, `created_at`, `updated_at` | | Thêm | Xem mục 2 |

## 5. `rpt.org_daily_snapshot` — grain `(snapshot_date, organization_id)`

| # | Cột contract | Cột V5 | Cột V9 | Kiểu V9 | Trạng thái | Ghi chú |
|---|---|---|---|---|---|---|
| 1 | `snapshot_date` | `snapshot_date` | `snapshot_date` | DATE NOT NULL | Khớp | PK (1) |
| 2 | `organization_id` | `organization_id` | `organization_id` | BIGINT NOT NULL, FK | Khớp | PK (2). Giữ FK, xem Q2 |
| 3 | `country_code` | `country_code` | `country_code` | TEXT NOT NULL | Khớp | |
| 4 | `display_name` | `display_name` | `display_name` | TEXT NOT NULL | Khớp | |
| 5 | `tax_code` | — | `tax_code` | TEXT | Khớp | V5 thiếu |
| 6 | `industry` | — | `industry` | TEXT | Khớp | V5 thiếu |
| 7 | `is_b2b` | — | `is_b2b` | BOOLEAN NOT NULL | Khớp | V5 thiếu |
| 8 | `org_active` | — | `org_active` | BOOLEAN NOT NULL | Khớp | V5 thiếu |
| 9 | `root_tenant_path` | `scope_path` | `root_tenant_path` | ltree | Khớp (đổi tên từ V5) | Nullable: org có thể chưa gắn tenant gốc |
| 10 | `tenant_count` | — | `tenant_count` | INTEGER NOT NULL | Khớp | V5 thiếu |
| 11 | `branch_count` | `branch_count` | `branch_count` | INTEGER NOT NULL | Khớp | CHECK ≤ `tenant_count` |
| 12 | `vehicle_count` | — | `vehicle_count` | INTEGER NOT NULL | Khớp | V5 thiếu. Phải bằng `total_vehicles` của `fleet_daily_rollup` tại `root_tenant_path` cùng ngày (decision 006 mục 5) |
| 13 | `driver_count` | — | `driver_count` | INTEGER NOT NULL | Khớp | V5 thiếu |
| 14 | `user_count` | `user_count` | `user_count` | INTEGER NOT NULL | Khớp | |
| 15 | `active_user_count` | `active_user_count` | `active_user_count` | INTEGER NOT NULL | Khớp | CHECK ≤ `user_count` |
| 16 | `never_logged_in_count` | — | `never_logged_in_count` | INTEGER NOT NULL | Khớp | V5 thiếu. `first_login_at IS NULL` |
| 17 | `logged_in_7d_count` | — | `logged_in_7d_count` | INTEGER (nullable) | Khớp | V5 thiếu. NULL vì nguồn chưa có dữ liệu, xem Q3 |
| 18 | `is_new` | — | `is_new` | BOOLEAN NOT NULL | Khớp | V5 thiếu |
| − | — | `active_user_rate` | (bỏ) | | Đã bỏ | Không có trong contract, tính được lúc đọc |
| + | — | `created_at`, `updated_at` | `job_run_id`, `created_at`, `updated_at` | | Thêm | Xem mục 2 |

## 6. `rpt.user_daily_snapshot` — grain `(snapshot_date, user_account_id)`

| # | Cột contract | Cột V5 | Cột V9 | Kiểu V9 | Trạng thái | Ghi chú |
|---|---|---|---|---|---|---|
| 1 | `snapshot_date` | `snapshot_date` | `snapshot_date` | DATE NOT NULL | Khớp | PK (1) |
| 2 | `user_account_id` | `user_id` | `user_account_id` | BIGINT NOT NULL, FK | Khớp (đổi tên từ V5) | PK (2). Giữ FK, xem Q2 |
| 3 | `organization_id` | `organization_id` | `organization_id` | BIGINT, FK | Khớp | |
| 4 | `tenant_path` | `scope_path` | `tenant_path` | ltree | Khớp (đổi tên từ V5) | Path của primary tenant. V5 còn có `tenant_id`, V9 bỏ vì contract không có |
| 5 | `email_domain` | `email_domain` | `email_domain` | TEXT | Khớp | Chỉ lưu phần sau `@`, không lưu email đầy đủ (PII) |
| 6 | `display_name` | `username` | `display_name` | TEXT | Khớp (đổi tên từ V5) | Contract dùng tên hiển thị, không dùng username |
| 7 | `account_active` | — | `account_active` | BOOLEAN NOT NULL | Khớp | V5 thiếu |
| 8 | `role_codes` | — | `role_codes` | TEXT[] NOT NULL | Khớp | V5 thiếu. Sắp xếp tăng dần để chạy lại ra cùng giá trị |
| 9 | `first_login_at` | `first_login_at` | `first_login_at` | TIMESTAMPTZ | Khớp | |
| 10 | `last_login_at` | — | `last_login_at` | TIMESTAMPTZ | Khớp | V5 thiếu. NULL, xem Q3 |
| 11 | `days_since_login` | `days_since_login` | `days_since_login` | INTEGER, ≥ 0 | Khớp | NULL khi chưa có `last_login_at`, xem Q3 |
| 12 | `scope_mode` | — | `scope_mode` | TEXT + CHECK | Khớp | V5 thiếu. `SELF_ONLY`, `SELF_AND_CHILDREN`, `GLOBAL` |
| + | — | `status` | `membership_status` | TEXT + CHECK | Thêm | Đổi tên để không nhầm với `account_active`. Lấy từ `identity.user_membership.status` |
| + | — | `created_at`, `updated_at` | `job_run_id`, `created_at`, `updated_at` | | Thêm | Xem mục 2 |

## 7. Câu hỏi mở và giả định đang dùng

Theo chung/01 mục "Gặp chỗ contract chưa nói rõ": ghi giả định rồi làm tiếp. Khi mentor trả lời khác thì sửa bằng migration mới.

- **Q1: Nhóm driver trong `fleet_daily_rollup` khi backfill.** `biz.driver` không lưu lịch sử trạng thái. Giả định: job đọc trạng thái driver tại lúc chạy, nên chạy cho ngày hôm nay thì đúng, còn backfill ngày cũ chỉ là gần đúng. Test so khớp đáp án (golden test) không so ba cột này khi backfill.
- **Q2: Organization và user có bị xoá cứng không?** Giả định: không, chỉ xoá mềm bằng `active = false`. Vì vậy V9 giữ FK sang `identity.organization` và `identity.user_account`. Nếu nguồn có xoá cứng thì phải bỏ FK bằng migration mới, giống `vehicle_id` đang làm.
- **Q3: `last_login_at` không có ở nguồn.** `identity.user_account` chỉ có `first_login_at`. Giả định: `last_login_at`, `days_since_login`, `logged_in_7d_count` để NULL (nghĩa là "chưa biết"), không suy từ `first_login_at` vì sẽ ra số sai. Khi có nguồn (audit log đăng nhập) thì bổ sung.

## 8. Hệ quả

- Tham chiếu "decision 005" trong comment của V7/V9 giờ đã đúng file. Branch `feature/j1/w2-align-rpt-contract` (xoá các tham chiếu đó) không cần nữa và đã bỏ.
- Mọi thay đổi cột về sau phải thêm dòng vào bảng này, cùng MR với migration.

# Data Dictionary — Track J1 (Fleet Overview & Org/User)

Định nghĩa mọi bảng và cột `rpt.*` do J1 phụ trách, theo trạng thái schema **sau V11**.

- Migration: `V3` (dim + fleet bản đầu), `V5` (org/user bản đầu), `V7` và `V9` (tạo lại cho khớp contract), `V11` (index).
- Đối chiếu từng cột với contract và lịch sử đổi tên V3/V5 → V7/V9: `docs/decisions/005-align-rpt-tables-with-contract.md`.
- Định dạng path, ngày báo cáo, cách tính chỉ số: `docs/decisions/006-scope-path-dims-shared-metrics.md`.

---

## 0. Quy ước chung

| Quy ước | Nội dung |
|---|---|
| Kiểu ID | `BIGINT`, giống bảng nguồn (`biz.*`, `identity.*`) để join không phải ép kiểu |
| Kiểu path | Mọi cột path là `ltree`, định dạng theo decision 006 mục 1. Lọc theo cây bằng `<@`, không dùng `LIKE` |
| Ngày `snapshot_date` | Ngày báo cáo theo múi giờ `Asia/Ho_Chi_Minh`, khoảng `[D 00:00+07:00, D+1 00:00+07:00)` (decision 006 mục 2) |
| Khoá idempotency | `PRIMARY KEY` đúng grain. Job ghi bằng upsert `ON CONFLICT (<PK>) DO UPDATE`, chạy lại cùng ngày không sinh dòng mới |
| `NULL` ở cột đếm/ngày | Nghĩa là **"chưa biết / không so được"**, khác với `0` (**"đã so, không có"**) |
| Cột đếm không có `DEFAULT` | Cố ý: job quên ghi cột thì `INSERT` lỗi ngay, không âm thầm thành 0 |
| `job_run_id` | Lineage: dòng do lần chạy job nào ghi. Không FK sang `ops.job_run_log` vì log bị dọn theo retention |
| `created_at` / `updated_at` | Thời điểm dòng được tạo / ghi đè lần cuối, dùng để debug khi job chạy lại |

---

## 1. `rpt.dim_tenant` — Dimension cây tổ chức
- **Mục đích:** Danh sách node tenant để sinh tập `scope_path` cần rollup, tìm `branch_path`, và map `tenant_path` của bản tin sang `owning_tenant_id`.
- **Grain:** Mỗi dòng là một node trong `identity.tenant` (hiện tại, SCD loại 1: ghi đè, không giữ lịch sử).
- **Nạp bởi:** job `dim_tenant_refresh`, upsert `ON CONFLICT (tenant_id) DO UPDATE`, chạy trước mọi job snapshot/rollup của ngày.
- **Migration:** V3.

| Tên cột | Kiểu dữ liệu | Nullable | Ràng buộc / Mặc định | Ý nghĩa & Mô tả |
|---|---|---|---|---|
| `tenant_id` | BIGINT | NO | PRIMARY KEY | ID node, bằng `identity.tenant.id` |
| `tenant_path` | ltree | NO | GiST index | Đường dẫn node trong cây, ví dụ `vn.xanh_ha_noi.cau_giay` |
| `country_code` | TEXT | NO | | Mã quốc gia của node (`vn`, `id`), cũng là label gốc của path |
| `organization_id` | BIGINT | YES | | Organization sở hữu node; NULL khi node chưa gắn organization |
| `org_unit_type` | TEXT | YES | CHECK `REGION`, `BRANCH`, `DEPARTMENT` hoặc NULL | Loại đơn vị. NULL ở node HQ (nguồn bắt buộc HQ có `org_unit_type` NULL) |
| `display_name` | TEXT | NO | | Tên hiển thị hiện tại của node |
| `parent_tenant_id` | BIGINT | YES | | ID node cha; NULL ở node gốc |
| `created_at` | TIMESTAMPTZ | NO | DEFAULT `now()` | Lần đầu node được nạp vào dim |
| `updated_at` | TIMESTAMPTZ | NO | DEFAULT `now()`, trigger `trg_dim_tenant_touch` | Lần upsert gần nhất; trigger cập nhật mỗi lần `UPDATE` |

**Giới hạn:** SCD 1 nên đổi tên hoặc đổi node cha thì mất lịch sử ở dim. Báo cáo ngày cũ không sai vì snapshot đã lưu path và tên tại thời điểm chụp.

---

## 2. `rpt.dim_date` — Dimension lịch
- **Mục đích:** Bảng lịch dùng chung J1–J2 để join theo tuần, tháng, ngày cuối tuần mà không tự tính trong query.
- **Grain:** Mỗi dòng là một ngày lịch.
- **Nạp bởi:** dữ liệu cố định bằng `generate_series` 2020-01-01 → 2035-12-31 (decision 006 mục 3.2). **Chưa có migration nạp**, xem mục 7.
- **Migration:** V3.

| Tên cột | Kiểu dữ liệu | Nullable | Ràng buộc / Mặc định | Ý nghĩa & Mô tả |
|---|---|---|---|---|
| `date_actual` | DATE | NO | PRIMARY KEY | Ngày lịch; join bằng `snapshot_date = date_actual` |
| `year` | INTEGER | NO | | Năm dương lịch |
| `month` | SMALLINT | NO | | Tháng 1–12 |
| `day` | SMALLINT | NO | | Ngày trong tháng 1–31 |
| `iso_week` | SMALLINT | NO | | Số tuần ISO 8601 (1–53) |
| `day_of_week` | SMALLINT | NO | | Thứ theo ISO: thứ 2 = 1 … chủ nhật = 7 |
| `is_weekend` | BOOLEAN | NO | | `true` khi thứ 7 hoặc chủ nhật |

---

## 3. `rpt.vehicle_daily_snapshot` — Trạng thái từng xe theo ngày
- **Mục đích:** Periodic snapshot: ảnh chụp trạng thái mỗi xe cuối ngày D. Là nguồn duy nhất để tính `fleet_daily_rollup` và so sánh D với D-1/D-7.
- **Grain:** `(snapshot_date, vehicle_id)`. Xe có mặt ngày D khi đã tạo trước hết ngày D và chưa bị xoá trước đầu ngày D.
- **Migration:** V7 (tạo lại từ V3). Index thêm ở V11.

| Tên cột | Kiểu dữ liệu | Nullable | Ràng buộc / Mặc định | Ý nghĩa & Mô tả |
|---|---|---|---|---|
| `snapshot_date` | DATE | NO | PK (1) | Ngày báo cáo D |
| `vehicle_id` | BIGINT | NO | PK (2), **không FK** | ID xe (`biz.vehicle.id`). Không FK vì xe bị xoá cứng ở nguồn vẫn phải còn trong snapshot lịch sử |
| `country_code` | TEXT | NO | | Mã quốc gia của xe |
| `organization_id` | BIGINT | YES | | Organization sở hữu xe tại ngày D |
| `owning_tenant_path` | ltree | NO | GiST index; GiST `(snapshot_date, owning_tenant_path)` ở V11 | Path node sở hữu xe **tại ngày D** (denormalize). Xe thuộc scope `s` khi `owning_tenant_path <@ s` |
| `branch_path` | ltree | YES | | Path node tổ tiên gần nhất có `org_unit_type = 'BRANCH'`; NULL khi xe không nằm dưới branch nào |
| `vin` | TEXT | NO | | Số khung xe |
| `license_plate` | TEXT | YES | | Biển số; NULL khi xe chưa đăng ký biển |
| `model_code` | TEXT | YES | | Mã model xe |
| `org_display_name` | TEXT | YES | | Tên organization **tại thời điểm snapshot** (denormalize), không join lại khi đọc |
| `status` | TEXT | NO | CHECK `OPERATIONAL`, `MAINTENANCE`, `RETIRED`; index `(snapshot_date, status)` | Trạng thái xe cuối ngày D, lấy từ bản tin `vehicle.state.changed` cuối cùng trước hết ngày D |
| `status_reason` | TEXT | YES | | Lý do của trạng thái (ví dụ lý do bảo dưỡng) |
| `lock_state` | TEXT | YES | CHECK `LOCKED`, `UNLOCKED`, `UNKNOWN` hoặc NULL | Trạng thái khoá xe |
| `has_active_driver` | BOOLEAN | NO | CHECK `has_active_driver = (driver_id IS NOT NULL)` | Xe có driver đang hiệu lực tại ngày D |
| `driver_id` | BIGINT | YES | Không FK | ID driver đang gắn xe; NULL khi không có driver |
| `driver_display` | TEXT | YES | | Tên driver **tại thời điểm snapshot** (denormalize) |
| `unassigned_days` | INTEGER | NO | CHECK `>= 0` | 0 nếu có driver. Không có driver: số ngày từ ngày đầu của chuỗi ngày liên tục không driver tới D (ngày đầu mất driver = 0) |
| `is_new` | BOOLEAN | NO | | `vehicle_id` có ở D mà không có ở D-1. Ngày đầu tiên (không có D-1) = `false` |
| `status_changed` | BOOLEAN | NO | | Xe có ở cả D và D-1 và `status` khác nhau |
| `owning_tenant_id` | BIGINT | NO | FK `identity.tenant(id)` | ID node sở hữu; join `dim_tenant` bằng khoá số. Cột thêm ngoài contract |
| `sync_status` | TEXT | YES | CHECK `LINKED`, `RELATED_ONLY`, `CONFLICT`, `DETACHED` hoặc NULL | Trạng thái đồng bộ OneProfile, lấy từ bản tin. NULL khi xe chưa đồng bộ lần nào. Cột thêm |
| `job_run_id` | UUID | YES | Không FK | Xem mục 0 |
| `created_at` | TIMESTAMPTZ | NO | DEFAULT `now()` | Xem mục 0 |
| `updated_at` | TIMESTAMPTZ | NO | DEFAULT `now()` | Xem mục 0 |

---

## 4. `rpt.fleet_daily_rollup` — Tổng hợp đội xe theo node cây và ngày
- **Mục đích:** Số liệu cho `GET /reports/fleet-overview`: đếm xe theo trạng thái, gán driver, biến động so với D-1/D-7 cho **mọi node tổ tiên**.
- **Grain:** `(snapshot_date, scope_path)`. Mỗi node trong `dim_tenant` có đúng một dòng mỗi ngày, kể cả node 0 xe (các số đếm = 0).
- **Nguồn:** chỉ đọc `rpt.vehicle_daily_snapshot` (không đọc lại bảng nguồn), trừ nhóm driver.
- **Migration:** V7 (tạo lại từ V3). Index thêm ở V11.

| Tên cột | Kiểu dữ liệu | Nullable | Ràng buộc / Mặc định | Ý nghĩa & Mô tả |
|---|---|---|---|---|
| `snapshot_date` | DATE | NO | PK (1) | Ngày báo cáo D |
| `scope_path` | ltree | NO | PK (2); GiST index; btree `(scope_path, snapshot_date)` ở V11 | Node được tổng hợp. Số liệu gồm xe ở chính node và mọi node con cháu |
| `total_vehicles` | INTEGER | NO | CHECK = tổng 3 status = assigned + unassigned | Số xe trong snapshot D có path `<@ scope_path`, **mọi status kể cả `RETIRED`**. Dùng chung định nghĩa với J2 (`vehicles_total`) |
| `operational_count` | INTEGER | NO | | Số xe `status = 'OPERATIONAL'` |
| `maintenance_count` | INTEGER | NO | | Số xe `status = 'MAINTENANCE'` |
| `retired_count` | INTEGER | NO | | Số xe `status = 'RETIRED'` |
| `assigned_count` | INTEGER | NO | | Số xe `has_active_driver = true` |
| `unassigned_count` | INTEGER | NO | | Số xe `has_active_driver = false` |
| `unassigned_over_7d` | INTEGER | NO | CHECK `<= unassigned_count` | Số xe có `unassigned_days > 7` |
| `added_1d` | INTEGER | YES | | `\|S_s(D) \ S_s(D-1)\|`: xe có ở scope ngày D mà không có ngày D-1 (path theo từng ngày). NULL khi không có snapshot D-1 |
| `removed_1d` | INTEGER | YES | | `\|S_s(D-1) \ S_s(D)\|`. Xe đổi sang tenant con khác: removed ở node cũ, added ở node mới. NULL khi không có snapshot D-1 |
| `added_7d` | INTEGER | YES | | Như `added_1d` nhưng so D với D-7. NULL khi không có snapshot D-7 |
| `removed_7d` | INTEGER | YES | | Như `removed_1d` nhưng so D với D-7 |
| `total_drivers` | INTEGER | NO | | Tổng driver thuộc scope. Đọc từ nguồn lúc chạy job, backfill ngày cũ chỉ gần đúng (decision 005, Q1) |
| `drivers_active` | INTEGER | NO | CHECK `<= total_drivers` | Số driver đang hoạt động (cùng giới hạn Q1) |
| `drivers_unassigned` | INTEGER | NO | CHECK `<= total_drivers` | Số driver không gắn xe nào (cùng giới hạn Q1) |
| `job_run_id` | UUID | YES | Không FK | Xem mục 0 |
| `created_at` | TIMESTAMPTZ | NO | DEFAULT `now()` | Xem mục 0 |
| `updated_at` | TIMESTAMPTZ | NO | DEFAULT `now()` | Xem mục 0 |

**Ràng buộc toàn dòng:** `fleet_daily_rollup_non_negative` (mọi cột đếm ≥ 0, NULL bỏ qua).

**Tỷ lệ không lưu:** tỷ lệ hoạt động (`operational_count / total_vehicles`) tính ở API bằng `BigDecimal`, trả `null` khi `total_vehicles = 0`.

---

## 5. `rpt.org_daily_snapshot` — Tình trạng organization theo ngày
- **Mục đích:** Ảnh chụp mỗi organization theo ngày: quy mô cây tổ chức, xe, driver, user và mức độ đăng nhập.
- **Grain:** `(snapshot_date, organization_id)`.
- **Migration:** V9 (tạo lại từ V5).

| Tên cột | Kiểu dữ liệu | Nullable | Ràng buộc / Mặc định | Ý nghĩa & Mô tả |
|---|---|---|---|---|
| `snapshot_date` | DATE | NO | PK (1) | Ngày báo cáo D |
| `organization_id` | BIGINT | NO | PK (2), FK `identity.organization(id)` | ID organization. Giữ FK vì giả định nguồn chỉ xoá mềm (decision 005, Q2) |
| `country_code` | TEXT | NO | | Mã quốc gia của organization |
| `display_name` | TEXT | NO | | Tên organization tại ngày D |
| `tax_code` | TEXT | YES | | Mã số thuế |
| `industry` | TEXT | YES | | Ngành nghề |
| `is_b2b` | BOOLEAN | NO | | Organization là khách hàng doanh nghiệp |
| `org_active` | BOOLEAN | NO | | Organization còn hoạt động (`active` ở nguồn) tại ngày D |
| `root_tenant_path` | ltree | YES | GiST index | Path node gốc của organization; NULL khi chưa gắn tenant gốc |
| `tenant_count` | INTEGER | NO | | Số node tenant thuộc organization |
| `branch_count` | INTEGER | NO | CHECK `<= tenant_count` | Số node có `org_unit_type = 'BRANCH'` |
| `vehicle_count` | INTEGER | NO | | Số xe của organization ngày D. Phải bằng `fleet_daily_rollup.total_vehicles` tại `root_tenant_path` cùng ngày (test đối chiếu) |
| `driver_count` | INTEGER | NO | | Số driver của organization |
| `user_count` | INTEGER | NO | | Số tài khoản user thuộc organization |
| `active_user_count` | INTEGER | NO | CHECK `<= user_count` | Số tài khoản `active = true` |
| `never_logged_in_count` | INTEGER | NO | CHECK `<= user_count` | Số user có `first_login_at IS NULL` |
| `logged_in_7d_count` | INTEGER | YES | CHECK `<= user_count` khi có giá trị | Số user đăng nhập trong 7 ngày tới D. **Hiện luôn NULL**: nguồn không có `last_login_at` (decision 005, Q3) |
| `is_new` | BOOLEAN | NO | | Organization có ở D mà không có ở D-1 |
| `job_run_id` | UUID | YES | Không FK | Xem mục 0 |
| `created_at` | TIMESTAMPTZ | NO | DEFAULT `now()` | Xem mục 0 |
| `updated_at` | TIMESTAMPTZ | NO | DEFAULT `now()` | Xem mục 0 |

**Ràng buộc toàn dòng:** `org_daily_snapshot_non_negative` (mọi cột đếm ≥ 0).

---

## 6. `rpt.user_daily_snapshot` — Tình trạng tài khoản user theo ngày
- **Mục đích:** Ảnh chụp mỗi tài khoản user theo ngày: thuộc đâu, role gì, đăng nhập ra sao. Không lưu PII đầy đủ.
- **Grain:** `(snapshot_date, user_account_id)`.
- **Migration:** V9 (tạo lại từ V5).

| Tên cột | Kiểu dữ liệu | Nullable | Ràng buộc / Mặc định | Ý nghĩa & Mô tả |
|---|---|---|---|---|
| `snapshot_date` | DATE | NO | PK (1) | Ngày báo cáo D |
| `user_account_id` | BIGINT | NO | PK (2), FK `identity.user_account(id)` | ID tài khoản. Giữ FK vì giả định nguồn chỉ xoá mềm (Q2) |
| `organization_id` | BIGINT | YES | FK `identity.organization(id)`; index `(snapshot_date, organization_id)` | Organization của user |
| `tenant_path` | ltree | YES | GiST index | Path primary tenant của user tại ngày D |
| `email_domain` | TEXT | YES | | **Chỉ phần sau `@`** (ví dụ `xanhsm.vn`). Không lưu email đầy đủ |
| `display_name` | TEXT | YES | | Tên hiển thị của user |
| `account_active` | BOOLEAN | NO | | Tài khoản còn hoạt động tại ngày D |
| `role_codes` | TEXT[] | NO | Không DEFAULT | Mảng `role_code` hiệu lực tại ngày D, **sắp xếp tăng dần** để chạy lại ra cùng giá trị. Mảng rỗng = không có role |
| `first_login_at` | TIMESTAMPTZ | YES | | Lần đăng nhập đầu tiên; NULL = chưa từng đăng nhập |
| `last_login_at` | TIMESTAMPTZ | YES | | Lần đăng nhập gần nhất. **Hiện luôn NULL**, nguồn chưa có (Q3) |
| `days_since_login` | INTEGER | YES | CHECK `>= 0` khi có giá trị | Số ngày từ `last_login_at` tới D. NULL khi `last_login_at` NULL |
| `scope_mode` | TEXT | YES | CHECK `SELF_ONLY`, `SELF_AND_CHILDREN`, `GLOBAL` hoặc NULL | Phạm vi dữ liệu user được xem |
| `membership_status` | TEXT | YES | CHECK `ACTIVE`, `SUSPENDED`, `EXPIRED` hoặc NULL | `identity.user_membership.status` tại primary tenant. Cột thêm ngoài contract |
| `job_run_id` | UUID | YES | Không FK | Xem mục 0 |
| `created_at` | TIMESTAMPTZ | NO | DEFAULT `now()` | Xem mục 0 |
| `updated_at` | TIMESTAMPTZ | NO | DEFAULT `now()` | Xem mục 0 |

---

## 7. Việc còn mở

- **`rpt.dim_date` chưa được nạp.** Decision 006 dự kiến nạp bằng V11, nhưng V11 đã dùng cho index. Cần một migration mới của J1 (số tiếp theo sau khi chốt với J2 về V10) chứa `INSERT … SELECT generate_series(...)`.
- **Q1–Q3 của decision 005** (driver khi backfill, xoá cứng org/user, `last_login_at`) vẫn là giả định. Mentor trả lời khác thì sửa bằng migration mới và cập nhật file này cùng MR.

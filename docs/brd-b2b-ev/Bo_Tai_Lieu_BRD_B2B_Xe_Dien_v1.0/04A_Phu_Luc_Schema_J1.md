# Phụ lục schema J1 — nguyên văn tài liệu nguồn

Phiên bản: 1.0 · Ngày: 22/10/2026 · Trạng thái: Dự thảo đầy đủ để thẩm định nghiệp vụ

Nguồn: docs/data-dictionary-j1.md. Giữ nguyên nội dung, kể cả giới hạn phiên bản.

# Data Dictionary — Track J1 (Fleet Overview & Org/User)

Định nghĩa mọi bảng và cột `rpt.*` do J1 phụ trách, theo trạng thái schema **sau V18**.

- Migration: `V3` (dim + fleet bản đầu), `V5` (org/user bản đầu), `V7` và `V9` (tạo lại cho khớp contract), `V11` (index), `V13` (cây tenant + `dim_date` 2026, của J2), `V14` (`dim_date` 2020–2035), `V15` (dữ liệu mock driver/user), `V16` (partition `ops.request_log`, `rpt.request_hourly_rollup`, của J2), `V17` (partition snapshot xe), `V18` (index `ops.ingest_event`).
- Đối chiếu từng cột với contract và lịch sử đổi tên V3/V5 → V7/V9: `docs/decisions/005-align-rpt-tables-with-contract.md`.
- Định dạng path, ngày báo cáo, cách tính chỉ số: `docs/decisions/006-scope-path-dims-shared-metrics.md`.
- Job ghi các bảng, quy tắc tính từng cột, giới hạn: `docs/decisions/008-w3-fleet-jobs.md`. Cột nào nằm ở snapshot, cột nào ở rollup và vì sao: `docs/snapshot-vs-rollup-j1.md`.

---

## 0. Quy ước chung

| Quy ước | Nội dung |
|---|---|
| Kiểu ID | `BIGINT`, giống bảng nguồn (`biz.*`, `identity.*`) để join không phải ép kiểu |
| Kiểu path | Mọi cột path là `ltree`, định dạng theo decision 006 mục 1. Lọc theo cây bằng `<@`, không dùng `LIKE` |
| Ngày `snapshot_date` | Ngày báo cáo theo múi giờ `Asia/Ho_Chi_Minh`, khoảng `[D 00:00+07:00, D+1 00:00+07:00)` (decision 006 mục 2) |
| Khoá idempotency | `PRIMARY KEY` đúng grain. Job ghi **thay cả ngày**: `DELETE` ngày D rồi `INSERT`, trong một transaction. Chạy lại cùng ngày cho cùng kết quả, không sinh dòng trùng, và không sót dòng của xe/org/user đã biến mất |
| Thứ tự job mỗi ngày | `dim_tenant_refresh` → `fleet_vehicle_snapshot` → `fleet_daily_rollup` → `org_daily_snapshot` → `user_daily_snapshot`. Job cần ngày trước hoặc output của job khác mà thiếu thì **FAILED** (decision 008) |
| `NULL` ở cột đếm/ngày | Nghĩa là **"chưa biết / không so được"**, khác với `0` (**"đã so, không có"**) |
| Cột đếm không có `DEFAULT` | Cố ý: job quên ghi cột thì `INSERT` lỗi ngay, không âm thầm thành 0 |
| `job_run_id` | Lineage: dòng do lần chạy job nào ghi. Không FK sang `ops.job_run_log` vì log bị dọn theo retention |
| `created_at` / `updated_at` | Thời điểm dòng được tạo / ghi đè lần cuối, dùng để debug khi job chạy lại |

---

## 1. `rpt.dim_tenant` — Dimension cây tổ chức
- **Mục đích:** Danh sách node tenant để sinh tập `scope_path` cần rollup, tìm `branch_path`, và map `tenant_path` của bản tin sang `owning_tenant_id`.
- **Grain:** Mỗi dòng là một node trong `identity.tenant` (hiện tại, SCD loại 1: ghi đè, không giữ lịch sử).
- **Nạp bởi:** V13 (lần đầu), sau đó job `dim_tenant_refresh`: upsert `ON CONFLICT (tenant_id) DO UPDATE`, chỉ ghi dòng thật sự khác (`IS DISTINCT FROM`), nên chạy lại không đổi `updated_at`. Chạy trước mọi job snapshot/rollup. Không xoá dòng khi tenant biến mất ở nguồn.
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

**Giới hạn:** SCD 1 nên đổi tên hoặc đổi node cha thì mất lịch sử ở dim. Báo cáo ngày cũ đã chụp không sai, vì snapshot lưu path và tên tại thời điểm chụp. Nhưng nếu một tenant **đổi path** sau khi đã có bản tin mang path cũ, thì **build lại** ngày cũ sẽ FAILED ("tenant_path is not in rpt.dim_tenant"), xem mục 7.

---

## 2. `rpt.dim_date` — Dimension lịch
- **Mục đích:** Bảng lịch dùng chung J1–J2 để join theo tuần, tháng, ngày cuối tuần mà không tự tính trong query.
- **Grain:** Mỗi dòng là một ngày lịch.
- **Nạp bởi:** dữ liệu cố định bằng `generate_series`: V13 (năm 2026), V14 (2020-01-01 → 2035-12-31, `ON CONFLICT DO NOTHING`). Cùng công thức ở cả hai.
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
- **Nạp bởi:** job `fleet_vehicle_snapshot`. Nguồn là `ops.ingest_event`: bản tin `vehicle.state.changed` hợp lệ cuối cùng trước `(D+1) 00:00 +07` (trùng giờ thì `event_id` lớn hơn thắng, bản tin `status` lạ bị loại trước), cộng `dim_tenant` (tenant id, branch), `identity.organization` (tên org hiện tại), `biz.driver` (tên driver hiện tại). `is_new`, `status_changed`, `unassigned_days` so với snapshot D-1, không đọc lại bản tin cũ.
- **Migration:** V7 (tạo lại từ V3), index thêm ở V11. **V17: partition `RANGE (snapshot_date)` theo tháng** (`vehicle_daily_snapshot_y2026m08` … `_y2027m12`, cộng `_default`). Index tạo trên bảng cha nên có ở mọi partition. Query lọc 1 ngày chỉ quét partition của tháng đó (`docs/explain-w3-j1.md`).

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
- **Nguồn:** job `fleet_daily_rollup`, một câu `INSERT … SELECT` chỉ đọc `rpt.vehicle_daily_snapshot` (không đọc lại bản tin), trừ nhóm driver đọc `biz.driver`. Cần snapshot ngày D đã SUCCESS. API `GET /reports/fleet-overview`, Grafana và J2 cùng **đọc bảng đã lưu**.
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
| `total_drivers` | INTEGER | NO | | Driver **có hiệu lực cuối ngày D** (`effective_from < (D+1) 00:00 +07`, `effective_until` NULL hoặc `>=` mốc đó) với `COALESCE(branch_path, owning_tenant_path) <@ scope_path` (decision 008 D6) |
| `drivers_active` | INTEGER | NO | CHECK `<= total_drivers` | Trong số đó, driver có `status = 'ACTIVE'`. `status` là giá trị **hiện tại** ở nguồn (không có lịch sử, decision 005 Q1) |
| `drivers_unassigned` | INTEGER | NO | CHECK `<= total_drivers` | Trong số đó, driver không phải `driver_id` của **bất kỳ** xe nào trong snapshot D (kể cả xe ở scope khác) |
| `job_run_id` | UUID | YES | Không FK | Xem mục 0 |
| `created_at` | TIMESTAMPTZ | NO | DEFAULT `now()` | Xem mục 0 |
| `updated_at` | TIMESTAMPTZ | NO | DEFAULT `now()` | Xem mục 0 |

**Ràng buộc toàn dòng:** `fleet_daily_rollup_non_negative` (mọi cột đếm ≥ 0, NULL bỏ qua).

**Tỷ lệ không lưu:** `active_rate` = `operational_count / total_vehicles` tính ở API (`Ratio`, 4 chữ số thập phân), trả `null` khi `total_vehicles = 0`.

**Đối chiếu J1–J2:** `total_vehicles` phải bằng `rpt.telemetry_daily_rollup.vehicles_total` trên mọi (ngày, scope), và hai bảng có cùng tập `scope_path` (decision 006 §5.1). Kiểm bằng `FleetTelemetryReconciliationTest`.

---

## 5. `rpt.org_daily_snapshot` — Tình trạng organization theo ngày
- **Mục đích:** Ảnh chụp mỗi organization theo ngày: quy mô cây tổ chức, xe, driver, user và mức độ đăng nhập.
- **Grain:** `(snapshot_date, organization_id)`. Organization có mặt ngày D khi `created_at < (D+1) 00:00 +07`.
- **Nguồn:** job `org_daily_snapshot`, `INSERT … SELECT` trên `identity.organization`, `rpt.dim_tenant`, `rpt.vehicle_daily_snapshot`, `biz.driver`, `identity.user_account`/`user_membership`, `ops.audit_log`. Cần snapshot xe ngày D đã SUCCESS. Cột không có lịch sử ở nguồn (tên, cờ) lấy giá trị hiện tại.
- **Migration:** V9 (tạo lại từ V5).

| Tên cột | Kiểu dữ liệu | Nullable | Ràng buộc / Mặc định | Ý nghĩa & Mô tả |
|---|---|---|---|---|
| `snapshot_date` | DATE | NO | PK (1) | Ngày báo cáo D |
| `organization_id` | BIGINT | NO | PK (2), FK `identity.organization(id)` | ID organization. Giữ FK vì giả định nguồn chỉ xoá mềm (decision 005, Q2) |
| `country_code` | TEXT | NO | | Mã quốc gia của organization |
| `display_name` | TEXT | NO | | Tên organization tại ngày D |
| `tax_code` | TEXT | YES | | Mã số thuế |
| `industry` | TEXT | YES | | Ngành nghề |
| `is_b2b` | BOOLEAN | NO | | `identity.organization.is_b2b` |
| `org_active` | BOOLEAN | NO | | `identity.organization.active` (giá trị hiện tại) |
| `root_tenant_path` | ltree | YES | GiST index | Node của org có cha không thuộc org; NULL khi org chưa có tenant (hoặc có nhiều gốc) |
| `tenant_count` | INTEGER | NO | | Số node trong `dim_tenant` có `organization_id` = org |
| `branch_count` | INTEGER | NO | CHECK `<= tenant_count` | Trong số đó, node có `org_unit_type = 'BRANCH'` |
| `vehicle_count` | INTEGER | NO | | Số xe trong snapshot D có path `<@ root_tenant_path`; 0 khi không có root. Bằng `fleet_daily_rollup.total_vehicles` tại root cùng ngày (`OrgDailySnapshotGoldenTest`) |
| `driver_count` | INTEGER | NO | | Driver có hiệu lực cuối ngày D với `organization_id` = org |
| `user_count` | INTEGER | NO | | User có `created_at` trước hết ngày D, có membership chính còn hiệu lực cuối ngày D ở một tenant của org |
| `active_user_count` | INTEGER | NO | CHECK `<= user_count` | Trong số đó, `user_account.active = true` |
| `never_logged_in_count` | INTEGER | NO | CHECK `<= user_count` | Trong số đó, `first_login_at` NULL hoặc sau hết ngày D |
| `logged_in_7d_count` | INTEGER | YES | CHECK `<= user_count` khi có giá trị | Trong số đó, user có log `LOGIN` trong `ops.audit_log` trong khoảng `[D-6 00:00, D+1 00:00) +07` (decision 008 D4). `LOGIN_FAILED` không tính. Job luôn ghi giá trị (không còn NULL) |
| `is_new` | BOOLEAN | NO | | Organization có ở D mà không có ở D-1. Ngày đầu tiên (chưa từng chạy job) = `false` |
| `job_run_id` | UUID | YES | Không FK | Xem mục 0 |
| `created_at` | TIMESTAMPTZ | NO | DEFAULT `now()` | Xem mục 0 |
| `updated_at` | TIMESTAMPTZ | NO | DEFAULT `now()` | Xem mục 0 |

**Ràng buộc toàn dòng:** `org_daily_snapshot_non_negative` (mọi cột đếm ≥ 0).

---

## 6. `rpt.user_daily_snapshot` — Tình trạng tài khoản user theo ngày
- **Mục đích:** Ảnh chụp mỗi tài khoản user theo ngày: thuộc đâu, role gì, đăng nhập ra sao. Không lưu PII đầy đủ.
- **Grain:** `(snapshot_date, user_account_id)`. User có mặt ngày D khi `created_at < (D+1) 00:00 +07`.
- **Nguồn:** job `user_daily_snapshot`, `INSERT … SELECT` trên `identity.user_account`, `user_membership`, `rpt.dim_tenant`, `authz.user_role_assignment`, `ops.audit_log`. Không cần ngày trước hay job khác. "Membership chính tại D" = `is_primary`, `active_from < (D+1) 00:00 +07` (hoặc NULL), `active_until` NULL hoặc `>=` mốc đó; nhiều dòng thì lấy `active_from` mới nhất, rồi `id` lớn nhất.
- **Migration:** V9 (tạo lại từ V5).

| Tên cột | Kiểu dữ liệu | Nullable | Ràng buộc / Mặc định | Ý nghĩa & Mô tả |
|---|---|---|---|---|
| `snapshot_date` | DATE | NO | PK (1) | Ngày báo cáo D |
| `user_account_id` | BIGINT | NO | PK (2), FK `identity.user_account(id)` | ID tài khoản. Giữ FK vì giả định nguồn chỉ xoá mềm (Q2) |
| `organization_id` | BIGINT | YES | FK `identity.organization(id)`; index `(snapshot_date, organization_id)` | Organization của tenant thuộc membership chính tại D; NULL khi không có membership (hoặc tenant HQ) |
| `tenant_path` | ltree | YES | GiST index | Path tenant của membership chính tại D |
| `email_domain` | TEXT | YES | | `lower(split_part(email, '@', 2))`. **Chỉ phần sau `@`**, không lưu email đầy đủ (PII). NULL khi không có email hoặc email không có `@` |
| `display_name` | TEXT | YES | | Tên hiển thị hiện tại của user |
| `account_active` | BOOLEAN | NO | | `user_account.active` (giá trị hiện tại) |
| `role_codes` | TEXT[] | NO | Không DEFAULT | `role_code` có hiệu lực cuối ngày D (`effective_from` đã qua, chưa hết `effective_until`, chưa `revoked_at`), không trùng, sắp xếp `COLLATE "C"`. Mảng rỗng = không có role |
| `first_login_at` | TIMESTAMPTZ | YES | | Lần đăng nhập đầu tiên nếu đã xảy ra trước hết ngày D; NULL = tới ngày D chưa đăng nhập lần nào |
| `last_login_at` | TIMESTAMPTZ | YES | | `max(created_at)` của log `LOGIN` trong `ops.audit_log` trước hết ngày D (decision 008 D4). NULL khi chưa có log |
| `days_since_login` | INTEGER | YES | CHECK `>= 0` khi có giá trị | D − ngày (giờ +07) của `last_login_at`. NULL khi `last_login_at` NULL |
| `scope_mode` | TEXT | YES | CHECK `SELF_ONLY`, `SELF_AND_CHILDREN`, `GLOBAL` hoặc NULL | Mức rộng nhất trong các role có hiệu lực (`GLOBAL` > `SELF_AND_CHILDREN` > `SELF_ONLY`); NULL khi không có role |
| `membership_status` | TEXT | YES | CHECK `ACTIVE`, `SUSPENDED`, `EXPIRED` hoặc NULL | `status` **hiện tại** của membership chính tại D. User đổi tenant hiện `EXPIRED` ở các ngày trước khi đổi (nguồn không có lịch sử status). Cột thêm ngoài contract |
| `job_run_id` | UUID | YES | Không FK | Xem mục 0 |
| `created_at` | TIMESTAMPTZ | NO | DEFAULT `now()` | Xem mục 0 |
| `updated_at` | TIMESTAMPTZ | NO | DEFAULT `now()` | Xem mục 0 |

---

## 7. `ops.alert_state`, `ops.alert` — Alert của các rule J1 (V22)

Rule, ngưỡng và cách đo: `docs/alerts/metrics.md`; runbook: `docs/runbooks/`.

**`ops.alert_state`** — bộ nhớ của `RuleEvaluator` giữa hai lần đánh giá, một dòng cho mỗi (rule, scope).

| Cột | Kiểu | Null | Ý nghĩa |
|---|---|---|---|
| `rule_id` | VARCHAR(50) | NO | Tên trong `AlertRule` (`D1_UNASSIGNED_SPIKE`, `F3_JOB_NOT_RUN`, …). PK cùng `scope_key` |
| `scope_key` | TEXT | NO | `scope_path` với rule dữ liệu D1–D3; tên job với rule freshness F1–F3 |
| `is_open` | BOOLEAN | NO | Đang có alert mở |
| `breach_streak`, `ok_streak` | INTEGER ≥ 0 | NO | Số lần vi phạm / bình thường liên tiếp (consecutive, recovery) |
| `cooldown_until` | TIMESTAMPTZ | YES | Không mở alert mới trước thời điểm này |
| `last_observed_at` | TIMESTAMPTZ | YES | Quan sát cuối đã áp dụng; quan sát không mới hơn bị bỏ qua (đánh giá lại không đổi gì) |

**`ops.alert`** — mỗi lần bắn là một dòng; đóng thì giữ làm lịch sử.

| Cột | Kiểu | Null | Ý nghĩa |
|---|---|---|---|
| `id` | UUID | NO | PK |
| `rule_id`, `scope_key` | | NO | Như trên. Unique một phần `(rule_id, scope_key) WHERE status='OPEN'`: chống trùng ở tầng DB |
| `status` | VARCHAR(10) | NO | `OPEN` / `RESOLVED`; `resolved_at` NULL khi và chỉ khi `OPEN` |
| `opened_at`, `last_seen_at`, `resolved_at` | TIMESTAMPTZ | | Thời điểm của **quan sát** (cuối ngày dữ liệu hoặc lúc kiểm tra), không phải lúc ghi |
| `occurrences` | INTEGER ≥ 1 | NO | Số quan sát vi phạm trong lúc mở |
| `detail` | TEXT | YES | Giá trị ngắn, ví dụ `removed_1d=10 of 95 day=…`; không chứa dữ liệu cá nhân |
| `runbook` | TEXT | NO | Đường dẫn runbook của rule |

## 8. `meta` của Report API J1

Không phải cột bảng; mô tả ở đây để đội dùng API đọc cùng nghĩa với dữ liệu.

| Trường | Ý nghĩa |
|---|---|
| `data_as_of` | `finished_at` của lần build SUCCESS mới nhất của job tương ứng cho ngày được hỏi (`fleet_daily_rollup`, `fleet_vehicle_snapshot`, `org_daily_snapshot`, `user_daily_snapshot`); NULL nếu ngày chưa build |
| `generated_at` | Lúc tạo response |
| `revision` | Số lần ngày đó đã build SUCCESS (1 = lần đầu, tăng mỗi lần replay/backfill); 0 nếu chưa build |
| `next_cursor` | Chỉ ở `vehicles`, `users`: cursor trang sau, NULL ở trang cuối |

## 9. Việc còn mở

- **Đã đóng ở tuần 3:** `dim_date` đã được nạp (V13, V14); Q3 của decision 005 (`last_login_at`) đã có nguồn là `ops.audit_log` (decision 008 D4).
- **Q1, Q2 của decision 005** vẫn là giả định: status/tên driver, org, user không có lịch sử nên dùng giá trị hiện tại; org/user chỉ xoá mềm nên giữ FK.
- **Chạy lại một ngày cũ** không tự tính lại các ngày sau (các cột so với D-1/D-7 của ngày sau vẫn dùng dữ liệu cũ). Muốn đúng thì chạy lại từ D tới hết khoảng. Tự động tính lại là phần backfill tuần 4.
- **Tenant đổi path** sau khi đã có bản tin mang path cũ: build lại ngày cũ FAILED, vì `dim_tenant` là SCD 1. Sửa triệt để cần dim có lịch sử (SCD 2) hoặc bản tin mang `tenant_id`. Để tuần 4.
- **Partition sau 12/2027** chưa có (rơi vào `_default`). Tạo trước partition hằng tháng là việc tuần 4.
- **Việc của J2** (đã báo trong MR): V18 thêm BRIN lên `ops.ingest_event` của J2; ingest chưa kiểm tra payload theo decision 007 §6 (J2 đã nhận làm).

## 10. Export Parquet cho đội Data (tuần 5)

Lệnh backend một lần, không có endpoint HTTP. Mỗi lần chạy xuất một ngày, một scope (node và mọi node con, `<@`):

```bash
java -jar app.jar --spring.main.web-application-type=none --jobs.run.exit=true \
  --export.parquet.day=2026-09-22 --export.parquet.scope=vn --export.parquet.dir=build/export
```

- **File:** `<dataset>_<ngày>_<scope>.parquet` (nén ZSTD) và `<dataset>_<ngày>_<scope>.manifest.json` cạnh nó. File lớn để ngoài Git.
- **Snapshot đọc:** dữ liệu và `data_as_of` đọc trong **một transaction REPEATABLE READ read-only**, nên khớp nhau kể cả khi job đang chạy lại.
- **Ngày chưa build** (job tương ứng chưa có SUCCESS) thì lệnh dừng với lỗi, không ghi file rỗng.
- **Kiểu dữ liệu:** cố định trong `DuckDbParquetExporter`, không suy từ metadata. Path `ltree` → `VARCHAR`. `UUID` → `VARCHAR`. `NULL` giữ nguyên nghĩa "chưa biết" như ở bảng (§0).
- **Đối soát:** `ParquetExportIntegrationTest` đọc lại file bằng `read_parquet` của DuckDB, so số dòng, kiểu và từng giá trị với SQL trên PostgreSQL.

| Dataset | Grain | Job (lineage, `data_as_of`) | Cột |
|---|---|---|---|
| `fleet_daily_rollup` | `(snapshot_date, scope_path)` | `fleet_daily_rollup` | `snapshot_date DATE`, `scope_path VARCHAR`, 14 cột đếm `INTEGER` như §4, `job_run_id VARCHAR` |
| `vehicle_daily_snapshot` | `(snapshot_date, vehicle_id)` | `fleet_vehicle_snapshot` | `snapshot_date DATE`, `vehicle_id BIGINT`, `country_code`, `organization_id BIGINT`, `owning_tenant_path`, `branch_path`, `vin`, `license_plate`, `model_code`, `org_display_name`, `status`, `status_reason`, `lock_state`, `has_active_driver BOOLEAN`, `driver_id BIGINT`, `unassigned_days INTEGER`, `is_new BOOLEAN`, `status_changed BOOLEAN`, `sync_status`, `job_run_id`. Cột không ghi kiểu là `VARCHAR` |

**Cố ý không xuất:** `driver_display` (tên người, PII), `created_at`/`updated_at` (thời điểm ghi, không phải dữ liệu), `owning_tenant_id` (đã có `owning_tenant_path`).

**Manifest:** `dataset`, `snapshot_date`, `scope`, `rows`, `data_as_of` (ISO-8601 UTC), `job_run_ids`, `columns` (tên + kiểu), `file`, `sha256` của file Parquet.

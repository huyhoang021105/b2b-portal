# 006 — `scope_path`, ngày báo cáo, bảng dimension, `job_run_log` và chỉ số dùng chung J1–J2

- **Trạng thái:** Đã chốt (J1), chờ J2 review. Mục 5.3 cần J2 làm thêm việc
- **Ngày:** 2026-09-29
- **Bổ sung cho:** decision 004 (Flyway, bảng `ops.job_run_log`, contract bản tin chung)

Sổ tay J1 ghi rõ: *"cùng một thứ mà hai em ra hai con số khác nhau thì cả hai cùng bị chặn trần mức 3"*. File này chốt mọi định nghĩa mà J1 và J2 cùng dùng, để hai bên tính ra cùng một con số.

## 1. Định dạng `scope_path`

`scope_path` (và mọi cột path: `tenant_path`, `owning_tenant_path`, `branch_path`, `root_tenant_path`) là `ltree` lấy nguyên từ `identity.tenant.tenant_path`.

| Quy tắc | Giá trị | Lý do |
|---|---|---|
| Ký tự của một label | `[a-z0-9_]`, chữ thường | Giống dữ liệu nguồn (`vn.xanh_ha_noi.cau_giay`). Postgres so ltree phân biệt hoa thường, nên `VN.Xanh` và `vn.xanh` là hai node khác nhau |
| Độ dài một label | 1–64 ký tự | Tên tenant thực tế ngắn. Giới hạn chặt để giá trị rác không xuống tới DB |
| Độ sâu | 1–8 label | Khớp `CHECK (nlevel(tenant_path) <= 8)` của `identity.tenant` |
| Label đầu (root) | `country_code` của tenant: `vn`, `id` | Cây nguồn bắt đầu từ node quốc gia |
| Regex kiểm tra ở API | `^[a-z0-9_]{1,64}(\.[a-z0-9_]{1,64}){0,7}$` | Sai định dạng thì trả 422, không để lọt xuống DB thành 500 |

**Rollup theo cây:** một xe thuộc scope `s` khi `owning_tenant_path <@ s`, tức là nằm ở chính `s` hoặc ở node con cháu của `s`. Không dùng `LIKE 's%'`, vì `vn.xanh` sẽ khớp nhầm `vn.xanh_ha_noi`.

**Việc cần làm (không thuộc MR này):** DTO ingest hiện chấp nhận chữ hoa (`^[A-Za-z0-9_]+(\.[A-Za-z0-9_]+)*$`) và chưa giới hạn độ dài. Cần một MR nhỏ đổi sang regex ở bảng trên và thêm test.

## 2. Ngày báo cáo `snapshot_date`

- **Múi giờ báo cáo: `Asia/Ho_Chi_Minh` (UTC+07:00).** Sample trong contract đều ghi giờ `+07:00`. Hai quốc gia hiện có là `vn` và `id` (Jakarta, WIB) cùng lệch UTC+7, nên một múi giờ dùng chung được cho cả hệ thống.
- **Ngày D** là khoảng `[D 00:00+07:00, D+1 00:00+07:00)`. Trong SQL: `occurred_at >= :d::timestamp AT TIME ZONE 'Asia/Ho_Chi_Minh' AND occurred_at < (:d + 1)::timestamp AT TIME ZONE 'Asia/Ho_Chi_Minh'`.
- DB vẫn lưu `TIMESTAMPTZ`. Không dùng `occurred_at::date` hay `date_trunc('day', …)`, vì kết quả phụ thuộc timezone của session và sẽ lệch 7 tiếng khi container chạy UTC.
- Rollup theo giờ của J2 (`bucket_hour`) không bị ảnh hưởng, vì lệch 7 tiếng tròn giờ nên ranh giới giờ không đổi. Riêng mọi phép cộng theo ngày của J2 (telemetry) dùng cùng định nghĩa ngày D ở trên.
- Client sinh dữ liệu (`ground_truth*.json`) cũng quy ngày theo UTC+07:00.

## 3. Bảng dimension

### 3.1. `rpt.dim_tenant` — J1 phụ trách

- **Nguồn:** `identity.tenant`, kiểu SCD loại 1 (ghi đè, không giữ lịch sử).
- **Job nạp:** `dim_tenant_refresh`, upsert `ON CONFLICT (tenant_id) DO UPDATE`. Chạy **trước** mọi job snapshot/rollup theo ngày của cả J1 và J2, mỗi ngày một lần.
- **Dùng để:** sinh danh sách `scope_path` cần có dòng rollup (mục 5.2), tìm `branch_path` (node tổ tiên có `org_unit_type = 'BRANCH'`), map `tenant_path` của bản tin sang `owning_tenant_id`.
- **Giới hạn đã biết:** SCD 1 nên đổi tên hay chuyển node cha thì mất lịch sử. Snapshot đã lưu path tại thời điểm chụp (denormalize), nên báo cáo ngày cũ không bị sai.

### 3.2. `rpt.dim_date` — J1 phụ trách

- **Nạp một lần bằng migration mới của J1** (số lẻ tiếp theo, dự kiến V11), dùng `generate_series` từ `2020-01-01` tới `2035-12-31`. Đây là dữ liệu lịch cố định, xác định hoàn toàn, nên để trong migration được và chạy lại luôn ra cùng kết quả.
- `iso_week` và `day_of_week` theo ISO: thứ 2 = 1, chủ nhật = 7. `is_weekend` = thứ 7 hoặc chủ nhật.
- J2 join `dim_date` bằng `snapshot_date = date_actual`. Không tự tính tuần bằng hàm riêng.

## 4. Định nghĩa chỉ số fleet (J1 tính, J2 dùng lại)

Gọi `S(D)` là tập `vehicle_id` có dòng trong `rpt.vehicle_daily_snapshot` ngày D.

- **Xe có mặt trong snapshot ngày D:** xe đã được tạo trước hết ngày D và chưa bị xoá trước đầu ngày D. Xe bị xoá **trong** ngày D vẫn có mặt ở snapshot D, sang D+1 thì không còn, và `removed_1d` của D+1 đếm được nó (sổ tay J1, tuần 4).
- **Trạng thái của xe ngày D:** lấy bản tin `vehicle.state.changed` cuối cùng có `occurred_at` trước hết ngày D. Nếu trùng `occurred_at` thì bản có `event_id` lớn hơn thắng, để kết quả luôn xác định. Bản tin trùng `event_id` bị loại từ lúc ingest (decision 004). Chi tiết payload ở decision 007.
- **`is_new`:** `vehicle_id ∈ S(D)` và `vehicle_id ∉ S(D-1)`. Xe bị xoá rồi tạo lại cùng `id` thì ngày xuất hiện lại tính là mới. Như vậy `is_new` luôn khớp với `added_1d`. Ngày đầu tiên không có S(D-1) thì `is_new = false`.
- **`status_changed`:** xe có ở cả D và D-1 và `status` khác nhau.
- **`unassigned_days`:** 0 nếu có driver. Nếu không, bằng số ngày từ ngày đầu tiên của chuỗi ngày liên tục không có driver tới D. Ngày đầu mất driver thì bằng 0 (khớp sample: xe `VH03` mất driver ngày 15/09 có `unassigned_days = 0`).
- **`unassigned_over_7d`:** số xe có `unassigned_days > 7`.
- **`added_1d` / `removed_1d` tại scope `s`:** lấy `S_s(D)`, tập xe của D có path `<@ s` **theo path của chính ngày D**. Khi đó `added_1d = |S_s(D) \ S_s(D-1)|` và `removed_1d = |S_s(D-1) \ S_s(D)|`. Xe đổi sang tenant con khác thì bị tính removed ở node cũ và added ở node mới, còn ở node tổ tiên chung thì không đổi. Không có snapshot D-1 thì ghi NULL, không ghi 0.
- **`added_7d` / `removed_7d`:** giống trên nhưng so D với D-7.

## 5. Chỉ số dùng chung giữa J1 và J2

### 5.1. Danh sách

| Chỉ số | J1 (cột) | J2 (cột) | Định nghĩa chung |
|---|---|---|---|
| Tổng xe theo scope | `fleet_daily_rollup.total_vehicles` | `telemetry_daily_rollup.vehicles_total` | `count(*)` trên `rpt.vehicle_daily_snapshot` ngày D với `owning_tenant_path <@ scope_path`. Tính mọi status, kể cả `RETIRED`. **Không** phải "số xe có gửi telemetry" |
| Số xe của organization | `org_daily_snapshot.vehicle_count` | — | Bằng `total_vehicles` tại `root_tenant_path` của org cùng ngày |
| Tập scope có dòng rollup | `fleet_daily_rollup.scope_path` | `telemetry_daily_rollup.scope_path` | Mỗi node trong `rpt.dim_tenant` ngày D có đúng **một** dòng, kể cả node 0 xe (các chỉ số = 0). Hai bảng rollup cùng ngày phải có cùng tập `scope_path` |
| Ngày D | `snapshot_date` | `snapshot_date` | Mục 2 |
| Kiểu `vehicle_id` | BIGINT | BIGINT (xem 5.3) | Giống `biz.vehicle.id` |

**Bất biến kiểm chứng.** Test đối chiếu J1–J2 (sổ tay tuần 3) chạy câu này, kết quả phải rỗng:

```sql
SELECT f.snapshot_date, f.scope_path, f.total_vehicles, t.vehicles_total
FROM rpt.fleet_daily_rollup f
FULL JOIN rpt.telemetry_daily_rollup t USING (snapshot_date, scope_path)
WHERE f.total_vehicles IS DISTINCT FROM t.vehicles_total;
```

### 5.2. Ai tính trước

`vehicles_total` của J2 **đọc từ** `rpt.vehicle_daily_snapshot` của J1, không tự đếm lại từ `biz.vehicle` hay từ bản tin telemetry. Thứ tự job trong ngày D:

`dim_tenant_refresh` → `fleet_vehicle_snapshot` (J1) → `fleet_daily_rollup` (J1) và `telemetry_daily_rollup` (J2)

`vehicles_reporting` và `vehicles_silent` là của riêng J2. Điều kiện: `vehicles_reporting + vehicles_silent = vehicles_total`.

### 5.3. Việc J2 cần làm

- `rpt.telemetry_daily_snapshot.vehicle_id` đang là `VARCHAR(50)`, client sinh ID dạng chuỗi `0K8Z4M2Q7VH001`. Cần đổi sang `BIGINT` bằng migration mới (số chẵn), khi bảng còn rỗng. Client sinh `vehicle_id` dạng số, dùng **cùng tập 200 xe** với bản tin `vehicle.state.changed` của J1 (decision 007). Nếu không đổi thì không join được hai bảng và bất biến ở 5.1 không kiểm được.
- `rpt.telemetry_daily_rollup` sinh đủ một dòng cho mỗi node `dim_tenant`, như mục 5.1.

## 6. Cách dùng `ops.job_run_log`

Bảng đã chốt ở decision 004. Phần này chốt cách **ghi** để hai người ghi giống nhau.

- **`job_name`:** chữ thường, dạng `snake_case`, theo mẫu `<đối tượng>_<việc>`.
  - J1: `dim_tenant_refresh`, `fleet_vehicle_snapshot`, `fleet_daily_rollup`, `org_daily_snapshot`, `user_daily_snapshot`.
  - J2: `request_hourly_rollup`, `telemetry_daily_snapshot`, `telemetry_daily_rollup`, `error_case_grouping`.
- **Vòng đời một lần chạy:**
  1. Khi bắt đầu, INSERT một dòng `status = 'RUNNING'` và lấy `run_id` mới. Bắt đầu job = sinh dòng mới, không tái dùng `run_id` cũ.
  2. Ghi dữ liệu `rpt.*` bằng upsert theo khoá grain, set `job_run_id = run_id`.
  3. Khi kết thúc, UPDATE dòng đó thành `SUCCESS` hoặc `FAILED`, kèm `finished_at`, `duration_ms`, `records_processed`. Nếu lỗi thì kèm `error_message` đã rút gọn: không chứa payload, token hay dữ liệu cá nhân.
- **Chạy lại:** mỗi lần chạy lại là một dòng mới. Dữ liệu `rpt.*` vẫn giữ nguyên số liệu vì upsert theo grain; chỉ `job_run_id` trỏ sang lần chạy mới nhất.
- **`target_date`** là ngày D theo mục 2. **`target_hour`** chỉ dùng cho job theo giờ của J2, job theo ngày để NULL.
- **"Ngày D đã có snapshot"** (dùng cho quy ước NULL của `added_1d` / `added_7d`) nghĩa là tồn tại dòng `job_name = 'fleet_vehicle_snapshot' AND target_date = D AND status = 'SUCCESS'`. Không suy ra từ việc bảng snapshot có dòng hay không, vì một ngày 0 xe vẫn là ngày đã chạy.

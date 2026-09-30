# Snapshot hay rollup: cột nào nằm ở đâu và vì sao (J1)

Tài liệu đi kèm `docs/data-dictionary-j1.md` (định nghĩa từng cột) và `docs/decisions/008-w3-fleet-jobs.md` (quy tắc job). Ở đây chỉ trả lời hai câu hỏi:
1. Mỗi cột thuộc **snapshot** (một dòng cho mỗi thực thể mỗi ngày) hay **rollup** (một dòng cho mỗi node cây mỗi ngày), và vì sao không đặt ở chỗ kia.
2. Cột nào **không lấy thẳng được từ nguồn**, và dựa vào giả định nào.

## 1. Nguyên tắc chia

| | Snapshot (`vehicle_daily_snapshot`, `org_daily_snapshot`, `user_daily_snapshot`) | Rollup (`fleet_daily_rollup`) |
|---|---|---|
| Grain | Một thực thể (xe, org, user) × một ngày | Một node cây tenant × một ngày |
| Trả lời câu hỏi | "Xe X ngày D ở đâu, trạng thái gì, ai lái" | "Node N ngày D có bao nhiêu xe, biến động ra sao" |
| Được tính từ | Nguồn (bản tin, bảng `identity`, `biz`) | **Chỉ** snapshot đã lưu (cộng `biz.driver` cho nhóm driver) |
| Lưu thứ không lặp lại được | Có: trạng thái tại thời điểm chụp, vì nguồn không giữ lịch sử | Không: mọi số đều đếm lại được từ snapshot |

**Quy tắc:** thứ gì là thuộc tính của **một** thực thể và cần giữ đúng như ngày D thì đặt ở snapshot. Thứ gì là **phép đếm trên một tập** thì đặt ở rollup. Rollup không bao giờ đọc lại bản tin: nhờ vậy J1 và J2 đếm cùng một tập xe (decision 006 §5), và chạy lại rollup luôn ra cùng số.

## 2. Snapshot xe → rollup đội xe

| Cột | Ở đâu | Vì sao không ở chỗ kia |
|---|---|---|
| `status`, `has_active_driver`, `driver_id`, `owning_tenant_path` | Snapshot | Là trạng thái của một xe tại D. Rollup chỉ đếm chúng (`operational_count`, `assigned_count`, …). Nếu rollup tự tính từ bản tin, mỗi bảng sẽ có một cách chọn "bản tin cuối", dễ lệch nhau |
| `owning_tenant_path` **theo từng ngày** | Snapshot | Xe chuyển chi nhánh thì path đổi. `added_1d`/`removed_1d` phải so path **của ngày đó**, nên path phải được lưu theo ngày, không join lại cây hiện tại |
| `org_display_name`, `driver_display` | Snapshot (denormalize) | Tên tại thời điểm chụp; rollup không cần tên. Không join lại khi đọc, để báo cáo ngày cũ không đổi khi tên nguồn đổi |
| `branch_path` | Snapshot | Suy ra một lần từ cây lúc chụp (tổ tiên BRANCH gần nhất); cần để lọc và hiển thị theo xe |
| `unassigned_days` | Snapshot | Là **chuỗi** theo thời gian của từng xe (hôm qua + 1). Muốn tính thì phải có giá trị của chính xe đó ngày D-1, nên chỉ đặt được ở grain xe. Rollup chỉ đếm `unassigned_days > 7` |
| `is_new`, `status_changed` | Snapshot | So một xe giữa D và D-1. Rollup có phiên bản theo tập là `added_1d`/`removed_1d` |
| `total_vehicles`, `*_count`, `unassigned_over_7d` | Rollup | Phép đếm trên tập xe `<@ scope`. Lưu ở snapshot thì phải lặp lại ở mọi dòng xe |
| `added_1d/7d`, `removed_1d/7d` | Rollup | Hiệu **tập** `vehicle_id` giữa D và D-1/D-7 theo từng scope. NULL khi ngày mốc chưa có snapshot SUCCESS: "chưa biết", khác 0 |
| `total_drivers`, `drivers_active`, `drivers_unassigned` | Rollup | Đếm driver theo scope. Snapshot xe chỉ biết driver **đang gắn xe**; driver không gắn xe nào không có dòng snapshot, nên nhóm này phải đọc `biz.driver` |
| `active_rate` | Không lưu (API) | Tỉ lệ tính lại được từ 2 số đã lưu; lưu thêm thì có hai nguồn sự thật. API trả `null` khi `total_vehicles = 0` |

## 3. Org / user snapshot

| Cột | Ở đâu | Vì sao |
|---|---|---|
| `vehicle_count` (org) | Org snapshot | Đếm từ **snapshot xe** dưới `root_tenant_path`, không đọc rollup, để job org không phụ thuộc job rollup. Test bất biến kiểm tra nó bằng `total_vehicles` của rollup tại root |
| `user_count`, `active_user_count`, `never_logged_in_count`, `logged_in_7d_count` | Org snapshot | Đếm trên tập user của org ngày D, cùng quy tắc "membership chính tại D" với user snapshot (test kiểm hai bên khớp nhau) |
| `role_codes`, `scope_mode`, `membership_status`, `last_login_at` | User snapshot | Thuộc tính của một user tại D. Org chỉ cần các phép đếm |
| `email_domain` | User snapshot | Chỉ lưu tên miền, không lưu email (PII) |

## 4. Cột không lấy thẳng được từ nguồn, và giả định

| Cột | Vấn đề ở nguồn | Giả định / cách lấy |
|---|---|---|
| Mọi cột snapshot xe | `biz.vehicle` không có lịch sử | Dựng lại từ bản tin `vehicle.state.changed` (decision 008 D1). Bản tin mang trạng thái đầy đủ nên chỉ cần bản cuối trước hết ngày D |
| `org_display_name`, `driver_display` | Tên ở nguồn không có lịch sử | Tên **hiện tại** lúc chạy job. Ngày đã chụp giữ tên cũ; build lại ngày cũ thì lấy tên mới |
| `drivers_active`, `membership_status`, `org_active`, `account_active` | `status`/`active` không có lịch sử | Giá trị hiện tại cho mọi ngày (decision 005 Q1, decision 008). Chỉ các cột thời gian (`effective_*`, `active_from/until`, `revoked_at`, `created_at`) làm số đổi theo ngày |
| `last_login_at`, `logged_in_7d_count`, `days_since_login` | `user_account` không có `last_login_at` | Log `LOGIN` trong `ops.audit_log` (decision 008 D4); `LOGIN_FAILED` không tính |
| `total_drivers`, `drivers_unassigned` | Contract chưa định nghĩa | Decision 008 D6: driver có hiệu lực cuối ngày D, thuộc scope theo `COALESCE(branch_path, owning_tenant_path)`, "không gắn xe" xét mọi xe của snapshot D |
| `branch_path` | `biz.vehicle` không có cột branch | Tổ tiên gần nhất có `org_unit_type = 'BRANCH'` trong `dim_tenant` |
| `is_b2b` | Có ở nguồn (`organization.is_b2b`) | Lấy thẳng; dữ liệu mock đặt ở V15 |

## 5. Kiểm chứng

- Golden test so từng dòng: snapshot xe (5.610 dòng), rollup (210 × 16 cột), org (78 × 18), user (2.562 × 13).
- Bất biến giữa bảng: `org.vehicle_count = rollup.total_vehicles` tại root; số user theo org khớp giữa org và user snapshot; `fleet_daily_rollup.total_vehicles = telemetry_daily_rollup.vehicles_total` trên mọi (ngày, scope) (`FleetTelemetryReconciliationTest`, decision 006 §5.1).

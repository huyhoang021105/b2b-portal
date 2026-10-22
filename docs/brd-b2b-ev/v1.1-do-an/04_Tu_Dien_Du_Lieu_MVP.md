# Từ điển trường dữ liệu sáu phân hệ

Phiên bản 1.1 · Ngày 22/10/2026 · Phạm vi đồ án sinh viên · Dự thảo

## 1. Phạm vi và cách dùng

Chỉ giữ trường phục vụ sáu nhóm MVP: response báo cáo, tham số cần dùng và cột identity/authz để seed IDP. Không mang toàn bộ trường xe, raw telemetry hoặc thực thể bảo trì/sạc/kho vào phạm vi phải triển khai. Mỗi dòng mô tả field theo đúng ngữ cảnh; cùng tên ở hai API có thể có công thức khác nhau.

Các trường API được đối chiếu DTO hiện tại; bảng IDP là danh sách cột cần dùng, không thay thế toàn bộ DDL. Kiểu SQL/logic và JSON cần phân biệt: API có BIGINT dạng number, client JS/Excel phải giữ chính xác; không tự thay contract sang string. “Theo nguồn/contract” cần giữ nullable từ DB/query, không suy NOT NULL chỉ vì DTO dùng String.

Danh sách không chứa giá trị cá nhân, ciphertext hay token. Vai trò mới và tài khoản IDP là dữ liệu synthetic đề xuất; không chứng minh đã nạp vào DB.

## 2. Quan hệ tối thiểu

```mermaid
erDiagram
 USER_ACCOUNT ||--o{ USER_MEMBERSHIP : belongs
 TENANT ||--o{ USER_MEMBERSHIP : contains
 USER_ACCOUNT ||--o{ USER_ROLE_ASSIGNMENT : receives
 APP_ROLE ||--o{ USER_ROLE_ASSIGNMENT : grants_scope
 TENANT ||--o{ USER_ROLE_ASSIGNMENT : limits
 USER_ACCOUNT ||--o{ USER_PERMISSION_GRANT : receives
 PERMISSION ||--o{ USER_PERMISSION_GRANT : permits_or_denies
 VEHICLE_SNAPSHOT ||--o{ TELEMETRY_SNAPSHOT : measured_by_day
```

Quan hệ cuối là join theo ngày/vehicle và chọn revision, không khẳng định FK vật lý. Root organization cần được caller bao phủ để đọc tổng org. Driver không phải user_account; nguồn UAT có driver không có tài khoản, không tạo user chỉ để join report.

## 3. Danh mục trường theo nhóm


### Fleet.KPI

| Nhóm | Field | Kiểu | Nullable | Định nghĩa/quy tắc | Nguồn | Bằng chứng |
| --- | --- | --- | --- | --- | --- | --- |
| Fleet.KPI | snapshot_date | DATE / YYYY-MM-DD | Theo nguồn/contract; không suy từ kiểu Java | Ngày snapshot nghiệp vụ +07 | src/main/java/com/company/report/fleet/adapter/in/dto/FleetOverviewResponse.java | HT: contract API |
| Fleet.KPI | scope_path | TEXT | Theo nguồn/contract; không suy từ kiểu Java | Node báo cáo được chọn; phải nằm trong quyền | src/main/java/com/company/report/fleet/adapter/in/dto/FleetOverviewResponse.java | HT: contract API |
| Fleet.KPI | total_vehicles | INTEGER | Không | Tổng xe trong snapshot, gồm cả RETIRED | src/main/java/com/company/report/fleet/adapter/in/dto/FleetOverviewResponse.java | HT: contract API |
| Fleet.KPI | operational_count | INTEGER | Không | Số xe OPERATIONAL | src/main/java/com/company/report/fleet/adapter/in/dto/FleetOverviewResponse.java | HT: contract API |
| Fleet.KPI | maintenance_count | INTEGER | Không | Số xe MAINTENANCE | src/main/java/com/company/report/fleet/adapter/in/dto/FleetOverviewResponse.java | HT: contract API |
| Fleet.KPI | retired_count | INTEGER | Không | Số xe RETIRED | src/main/java/com/company/report/fleet/adapter/in/dto/FleetOverviewResponse.java | HT: contract API |
| Fleet.KPI | assigned_count | INTEGER | Không | Xe có tài xế active trong snapshot | src/main/java/com/company/report/fleet/adapter/in/dto/FleetOverviewResponse.java | HT: contract API |
| Fleet.KPI | unassigned_count | INTEGER | Không | Xe chưa có tài xế active | src/main/java/com/company/report/fleet/adapter/in/dto/FleetOverviewResponse.java | HT: contract API |
| Fleet.KPI | unassigned_over_7d | INTEGER | Không | Xe có unassigned_days >7 | src/main/java/com/company/report/fleet/adapter/in/dto/FleetOverviewResponse.java | HT: contract API |
| Fleet.KPI | added_1d | INTEGER nullable | Có | Xe mới xuất hiện trong scope so D−1; null thiếu mốc | src/main/java/com/company/report/fleet/adapter/in/dto/FleetOverviewResponse.java | HT: contract API |
| Fleet.KPI | removed_1d | INTEGER nullable | Có | Xe biến mất khỏi scope so D−1; null thiếu mốc | src/main/java/com/company/report/fleet/adapter/in/dto/FleetOverviewResponse.java | HT: contract API |
| Fleet.KPI | added_7d | INTEGER nullable | Có | Hiệu tập xe so D−7; null thiếu mốc | src/main/java/com/company/report/fleet/adapter/in/dto/FleetOverviewResponse.java | HT: contract API |
| Fleet.KPI | removed_7d | INTEGER nullable | Có | Xe mất khỏi scope so D−7; null thiếu mốc | src/main/java/com/company/report/fleet/adapter/in/dto/FleetOverviewResponse.java | HT: contract API |
| Fleet.KPI | total_drivers | INTEGER | Không | Tài xế hiệu lực theo định nghĩa job nguồn | src/main/java/com/company/report/fleet/adapter/in/dto/FleetOverviewResponse.java | HT: contract API |
| Fleet.KPI | drivers_active | INTEGER | Không | Tài xế trạng thái ACTIVE trong tập hiệu lực | src/main/java/com/company/report/fleet/adapter/in/dto/FleetOverviewResponse.java | HT: contract API |
| Fleet.KPI | drivers_unassigned | INTEGER | Không | Tài xế không gắn xe trong snapshot | src/main/java/com/company/report/fleet/adapter/in/dto/FleetOverviewResponse.java | HT: contract API |
| Fleet.KPI | active_rate | DECIMAL | Có | operational_count/total_vehicles; 0–1; null total=0 | src/main/java/com/company/report/fleet/adapter/in/dto/FleetOverviewResponse.java | HT: contract API |

### Fleet.Vehicle

| Nhóm | Field | Kiểu | Nullable | Định nghĩa/quy tắc | Nguồn | Bằng chứng |
| --- | --- | --- | --- | --- | --- | --- |
| Fleet.Vehicle | vehicle_id | BIGINT / JSON number | Không | ID xe, giữ chính xác BIGINT | src/main/java/com/company/report/fleet/adapter/in/VehicleListController.java | HT: contract API |
| Fleet.Vehicle | vin | TEXT | Theo nguồn/contract; không suy từ kiểu Java | VIN nguồn, có legacy ngắn; không ép tất cả 17 ký tự | src/main/java/com/company/report/fleet/adapter/in/VehicleListController.java | HT: contract API |
| Fleet.Vehicle | license_plate | TEXT | Có | Biển số; có thể null | src/main/java/com/company/report/fleet/adapter/in/VehicleListController.java | HT: contract API |
| Fleet.Vehicle | status | ENUM xe | Theo nguồn/contract; không suy từ kiểu Java | Trạng thái của đúng thực thể, không dùng enum case cho xe | src/main/java/com/company/report/fleet/adapter/in/VehicleListController.java | HT: contract API |
| Fleet.Vehicle | owning_tenant_path | TEXT | Theo nguồn/contract; không suy từ kiểu Java | Path sở hữu xe trong snapshot | src/main/java/com/company/report/fleet/adapter/in/VehicleListController.java | HT: contract API |
| Fleet.Vehicle | branch_path | TEXT | Có | Path chi nhánh, có thể null | src/main/java/com/company/report/fleet/adapter/in/VehicleListController.java | HT: contract API |
| Fleet.Vehicle | driver_id | BIGINT nullable | Có | ID tài xế, không đồng nhất user_account_id | src/main/java/com/company/report/fleet/adapter/in/VehicleListController.java | HT: contract API |
| Fleet.Vehicle | unassigned_days | INTEGER | Không | Số ngày liên tục không tài xế; ngày đầu là 0 | src/main/java/com/company/report/fleet/adapter/in/VehicleListController.java | HT: contract API |
| Fleet.Vehicle | is_new | BOOLEAN | Không | Xe xuất hiện ở D nhưng không D−1 theo job | src/main/java/com/company/report/fleet/adapter/in/VehicleListController.java | HT: contract API |
| Fleet.Vehicle | status_changed | BOOLEAN | Không | Status khác snapshot D−1 khi có đủ mốc | src/main/java/com/company/report/fleet/adapter/in/VehicleListController.java | HT: contract API |

### Organization

| Nhóm | Field | Kiểu | Nullable | Định nghĩa/quy tắc | Nguồn | Bằng chứng |
| --- | --- | --- | --- | --- | --- | --- |
| Organization | snapshot_date | DATE / YYYY-MM-DD | Theo nguồn/contract; không suy từ kiểu Java | Ngày snapshot nghiệp vụ +07 | src/main/java/com/company/report/identityreport/adapter/in/OrgOverviewController.java | HT: contract API |
| Organization | organization_id | BIGINT / JSON number | Không | ID tổ chức pháp nhân; có thể null trong user report | src/main/java/com/company/report/identityreport/adapter/in/OrgOverviewController.java | HT: contract API |
| Organization | display_name | TEXT | Theo nguồn/contract; không suy từ kiểu Java | Tên hiển thị tổ chức theo snapshot | src/main/java/com/company/report/identityreport/adapter/in/OrgOverviewController.java | HT: contract API |
| Organization | root_tenant_path | TEXT | Có | Root của organization; caller phải bao phủ root | src/main/java/com/company/report/identityreport/adapter/in/OrgOverviewController.java | HT: contract API |
| Organization | tenant_count | INTEGER | Không | Số tenant trong org | src/main/java/com/company/report/identityreport/adapter/in/OrgOverviewController.java | HT: contract API |
| Organization | branch_count | INTEGER | Không | Số nhánh của org | src/main/java/com/company/report/identityreport/adapter/in/OrgOverviewController.java | HT: contract API |
| Organization | vehicle_count | INTEGER | Không | Số xe toàn org | src/main/java/com/company/report/identityreport/adapter/in/OrgOverviewController.java | HT: contract API |
| Organization | driver_count | INTEGER | Không | Số tài xế toàn org | src/main/java/com/company/report/identityreport/adapter/in/OrgOverviewController.java | HT: contract API |
| Organization | user_count | INTEGER | Không | Số user toàn org | src/main/java/com/company/report/identityreport/adapter/in/OrgOverviewController.java | HT: contract API |
| Organization | active_user_count | INTEGER | Không | Số user active theo nguồn | src/main/java/com/company/report/identityreport/adapter/in/OrgOverviewController.java | HT: contract API |
| Organization | never_logged_in_count | INTEGER | Không | Số user chưa ghi nhận đăng nhập | src/main/java/com/company/report/identityreport/adapter/in/OrgOverviewController.java | HT: contract API |
| Organization | logged_in_7d_count | INTEGER nullable | Có | Có thể null do nguồn không đủ last_login_at | src/main/java/com/company/report/identityreport/adapter/in/OrgOverviewController.java | HT: contract API |

### UserReport

| Nhóm | Field | Kiểu | Nullable | Định nghĩa/quy tắc | Nguồn | Bằng chứng |
| --- | --- | --- | --- | --- | --- | --- |
| UserReport | user_account_id | BIGINT / JSON number | Không | ID danh tính portal | src/main/java/com/company/report/identityreport/adapter/in/UserListController.java | HT: contract API |
| UserReport | organization_id | BIGINT nullable | Có | ID tổ chức pháp nhân; có thể null trong user report | src/main/java/com/company/report/identityreport/adapter/in/UserListController.java | HT: contract API |
| UserReport | tenant_path | TEXT | Theo nguồn/contract; không suy từ kiểu Java | Path user/case theo contract đối tượng | src/main/java/com/company/report/identityreport/adapter/in/UserListController.java | HT: contract API |
| UserReport | email_domain | TEXT | Theo nguồn/contract; không suy từ kiểu Java | Phần domain email, không chứa email đầy đủ | src/main/java/com/company/report/identityreport/adapter/in/UserListController.java | HT: contract API |
| UserReport | account_active | BOOLEAN | Không | Cờ active tài khoản; không thay membership | src/main/java/com/company/report/identityreport/adapter/in/UserListController.java | HT: contract API |
| UserReport | role_codes | List<String> | Theo nguồn/contract; không suy từ kiểu Java | Danh sách role trong user snapshot | src/main/java/com/company/report/identityreport/adapter/in/UserListController.java | HT: contract API |
| UserReport | first_login_at | TIMESTAMP có timezone | Có | Lần đầu đăng nhập; null chưa có dữ liệu | src/main/java/com/company/report/identityreport/adapter/in/UserListController.java | HT: contract API |
| UserReport | last_login_at | TIMESTAMP có timezone | Có | Lần cuối đăng nhập nếu nguồn có | src/main/java/com/company/report/identityreport/adapter/in/UserListController.java | HT: contract API |
| UserReport | days_since_login | INTEGER nullable | Có | Số ngày từ lần login cuối; null khi chưa biết | src/main/java/com/company/report/identityreport/adapter/in/UserListController.java | HT: contract API |
| UserReport | membership_status | TEXT | Theo nguồn/contract; không suy từ kiểu Java | ACTIVE/SUSPENDED/EXPIRED theo nguồn | src/main/java/com/company/report/identityreport/adapter/in/UserListController.java | HT: contract API |

### ErrorReport.Hourly

| Nhóm | Field | Kiểu | Nullable | Định nghĩa/quy tắc | Nguồn | Bằng chứng |
| --- | --- | --- | --- | --- | --- | --- |
| ErrorReport.Hourly | bucket_hour | TIMESTAMP có timezone | Theo nguồn/contract; không suy từ kiểu Java | Mốc đầu giờ theo +07 trả Instant | src/main/java/com/company/report/requestreport/adapter/in/RequestReportResponse.java | HT: contract API |
| ErrorReport.Hourly | component | TEXT | Theo nguồn/contract; không suy từ kiểu Java | Thành phần hệ thống | src/main/java/com/company/report/requestreport/adapter/in/RequestReportResponse.java | HT: contract API |
| ErrorReport.Hourly | route_template | TEXT | Theo nguồn/contract; không suy từ kiểu Java | Mẫu route, không phải URL chứa thông tin cá nhân | src/main/java/com/company/report/requestreport/adapter/in/RequestReportResponse.java | HT: contract API |
| ErrorReport.Hourly | total_requests | BIGINT / JSON number | Không | Mọi request đúng nhóm/scope/cửa sổ | src/main/java/com/company/report/requestreport/adapter/in/RequestReportResponse.java | HT: contract API |
| ErrorReport.Hourly | error_count | BIGINT / JSON number | Không | Số CLIENT_ERROR/SERVER_ERROR/TIMEOUT | src/main/java/com/company/report/requestreport/adapter/in/RequestReportResponse.java | HT: contract API |
| ErrorReport.Hourly | error_rate_pct | DECIMAL | Theo nguồn/contract; không suy từ kiểu Java | error_count/total_requests×100; 0–100 | src/main/java/com/company/report/requestreport/adapter/in/RequestReportResponse.java | HT: contract API |
| ErrorReport.Hourly | client_error_4xx | BIGINT / JSON number | Không | Số lỗi client nhóm 4xx | src/main/java/com/company/report/requestreport/adapter/in/RequestReportResponse.java | HT: contract API |
| ErrorReport.Hourly | server_error_5xx | BIGINT / JSON number | Không | Số lỗi server nhóm 5xx | src/main/java/com/company/report/requestreport/adapter/in/RequestReportResponse.java | HT: contract API |
| ErrorReport.Hourly | timeout_count | BIGINT / JSON number | Không | Số timeout, có thể HTTP status 0 | src/main/java/com/company/report/requestreport/adapter/in/RequestReportResponse.java | HT: contract API |
| ErrorReport.Hourly | p50_duration_ms | DECIMAL nullable | Có | Percentile_cont 50 của raw duration, ms | src/main/java/com/company/report/requestreport/adapter/in/RequestReportResponse.java | HT: contract API |
| ErrorReport.Hourly | p95_duration_ms | DECIMAL nullable | Có | Percentile_cont 95, ms, không trung bình các p95 | src/main/java/com/company/report/requestreport/adapter/in/RequestReportResponse.java | HT: contract API |
| ErrorReport.Hourly | p99_duration_ms | DECIMAL nullable | Có | Percentile_cont 99, ms | src/main/java/com/company/report/requestreport/adapter/in/RequestReportResponse.java | HT: contract API |

### ErrorReport.TopErrors

| Nhóm | Field | Kiểu | Nullable | Định nghĩa/quy tắc | Nguồn | Bằng chứng |
| --- | --- | --- | --- | --- | --- | --- |
| ErrorReport.TopErrors | component | TEXT | Theo nguồn/contract; không suy từ kiểu Java | Thành phần hệ thống | src/main/java/com/company/report/requestreport/adapter/in/RequestReportResponse.java | HT: contract API |
| ErrorReport.TopErrors | route_template | TEXT | Theo nguồn/contract; không suy từ kiểu Java | Mẫu route, không phải URL chứa thông tin cá nhân | src/main/java/com/company/report/requestreport/adapter/in/RequestReportResponse.java | HT: contract API |
| ErrorReport.TopErrors | error_category | TEXT | Theo nguồn/contract; không suy từ kiểu Java | Nhóm lỗi; null nguồn chuẩn hóa theo query | src/main/java/com/company/report/requestreport/adapter/in/RequestReportResponse.java | HT: contract API |
| ErrorReport.TopErrors | error_code | TEXT | Có | Mã lỗi; có thể null | src/main/java/com/company/report/requestreport/adapter/in/RequestReportResponse.java | HT: contract API |
| ErrorReport.TopErrors | error_count | BIGINT / JSON number | Không | Số CLIENT_ERROR/SERVER_ERROR/TIMEOUT | src/main/java/com/company/report/requestreport/adapter/in/RequestReportResponse.java | HT: contract API |
| ErrorReport.TopErrors | total_requests | BIGINT / JSON number | Không | Mọi request đúng nhóm/scope/cửa sổ | src/main/java/com/company/report/requestreport/adapter/in/RequestReportResponse.java | HT: contract API |
| ErrorReport.TopErrors | error_rate_pct | DECIMAL | Theo nguồn/contract; không suy từ kiểu Java | error_count/total_requests×100; 0–100 | src/main/java/com/company/report/requestreport/adapter/in/RequestReportResponse.java | HT: contract API |
| ErrorReport.TopErrors | client_error_4xx | BIGINT / JSON number | Không | Số lỗi client nhóm 4xx | src/main/java/com/company/report/requestreport/adapter/in/RequestReportResponse.java | HT: contract API |
| ErrorReport.TopErrors | server_error_5xx | BIGINT / JSON number | Không | Số lỗi server nhóm 5xx | src/main/java/com/company/report/requestreport/adapter/in/RequestReportResponse.java | HT: contract API |
| ErrorReport.TopErrors | timeout_count | BIGINT / JSON number | Không | Số timeout, có thể HTTP status 0 | src/main/java/com/company/report/requestreport/adapter/in/RequestReportResponse.java | HT: contract API |

### ActionList

| Nhóm | Field | Kiểu | Nullable | Định nghĩa/quy tắc | Nguồn | Bằng chứng |
| --- | --- | --- | --- | --- | --- | --- |
| ActionList | id | TEXT | Theo nguồn/contract; không suy từ kiểu Java | ID case dạng chuỗi hoặc khóa bảng identity theo ngữ cảnh | src/main/java/com/company/report/errorcase/adapter/in/ErrorCaseResponse.java | HT: contract API |
| ActionList | fingerprint | TEXT | Theo nguồn/contract; không suy từ kiểu Java | Khóa gom các occurrence cùng loại theo detector | src/main/java/com/company/report/errorcase/adapter/in/ErrorCaseResponse.java | HT: contract API |
| ActionList | source | TEXT | Theo nguồn/contract; không suy từ kiểu Java | Nguồn phát hiện lỗi | src/main/java/com/company/report/errorcase/adapter/in/ErrorCaseResponse.java | HT: contract API |
| ActionList | component | TEXT | Theo nguồn/contract; không suy từ kiểu Java | Thành phần hệ thống | src/main/java/com/company/report/errorcase/adapter/in/ErrorCaseResponse.java | HT: contract API |
| ActionList | error_code | TEXT | Có | Mã lỗi; có thể null | src/main/java/com/company/report/errorcase/adapter/in/ErrorCaseResponse.java | HT: contract API |
| ActionList | severity | TEXT | Theo nguồn/contract; không suy từ kiểu Java | Mức P1/P2/P3 | src/main/java/com/company/report/errorcase/adapter/in/ErrorCaseResponse.java | HT: contract API |
| ActionList | status | TEXT | Theo nguồn/contract; không suy từ kiểu Java | Trạng thái của đúng thực thể, không dùng enum case cho xe | src/main/java/com/company/report/errorcase/adapter/in/ErrorCaseResponse.java | HT: contract API |
| ActionList | occurrence_count | BIGINT / JSON number | Không | Số lần lỗi đã ghi nhận | src/main/java/com/company/report/errorcase/adapter/in/ErrorCaseResponse.java | HT: contract API |
| ActionList | first_seen_at | TIMESTAMP có timezone | Theo nguồn/contract; không suy từ kiểu Java | Lần đầu thấy lỗi | src/main/java/com/company/report/errorcase/adapter/in/ErrorCaseResponse.java | HT: contract API |
| ActionList | last_seen_at | TIMESTAMP có timezone | Theo nguồn/contract; không suy từ kiểu Java | Lần gần nhất thấy lỗi | src/main/java/com/company/report/errorcase/adapter/in/ErrorCaseResponse.java | HT: contract API |
| ActionList | tenant_path | TEXT | Theo nguồn/contract; không suy từ kiểu Java | Path user/case theo contract đối tượng | src/main/java/com/company/report/errorcase/adapter/in/ErrorCaseResponse.java | HT: contract API |
| ActionList | assignee_user_id | TEXT | Có | Người được giao dạng string, nullable; không đổi tùy ý sang BIGINT | src/main/java/com/company/report/errorcase/adapter/in/ErrorCaseResponse.java | HT: contract API |
| ActionList | resolution_note | TEXT | Có | Ghi chú xử lý, có thể bỏ qua/đặt null theo PATCH | src/main/java/com/company/report/errorcase/adapter/in/ErrorCaseResponse.java | HT: contract API |
| ActionList | due_at | TIMESTAMP có timezone | Có | Hạn xử lý theo lịch hiện có; nullable | src/main/java/com/company/report/errorcase/adapter/in/ErrorCaseResponse.java | HT: contract API |
| ActionList | resolved_at | TIMESTAMP có timezone | Có | Thời điểm đóng, nullable | src/main/java/com/company/report/errorcase/adapter/in/ErrorCaseResponse.java | HT: contract API |
| ActionList | resolved_by | TEXT | Có | Actor đóng do server xác định | src/main/java/com/company/report/errorcase/adapter/in/ErrorCaseResponse.java | HT: contract API |

### Telemetry.Daily

| Nhóm | Field | Kiểu | Nullable | Định nghĩa/quy tắc | Nguồn | Bằng chứng |
| --- | --- | --- | --- | --- | --- | --- |
| Telemetry.Daily | date | DATE / YYYY-MM-DD | Theo nguồn/contract; không suy từ kiểu Java | Ngày báo cáo +07 | src/main/java/com/company/report/telemetry/adapter/in/TelemetryReportResponse.java | HT: contract API |
| Telemetry.Daily | scope_path | TEXT | Theo nguồn/contract; không suy từ kiểu Java | Node báo cáo được chọn; phải nằm trong quyền | src/main/java/com/company/report/telemetry/adapter/in/TelemetryReportResponse.java | HT: contract API |
| Telemetry.Daily | vehicles_total | BIGINT / JSON number | Không | Mẫu số từ Fleet đúng ngày/scope | src/main/java/com/company/report/telemetry/adapter/in/TelemetryReportResponse.java | HT: contract API |
| Telemetry.Daily | vehicles_reporting | BIGINT / JSON number | Không | Đếm row latest hợp quyền, kể cả row MISSING ở daily API | src/main/java/com/company/report/telemetry/adapter/in/TelemetryReportResponse.java | HT: contract API |
| Telemetry.Daily | vehicles_silent | BIGINT / JSON number | Không | Xe không có latest snapshot được phép đọc | src/main/java/com/company/report/telemetry/adapter/in/TelemetryReportResponse.java | HT: contract API |
| Telemetry.Daily | vehicles_missing | BIGINT / JSON number | Không | Không row hợp quyền hoặc row có status MISSING | src/main/java/com/company/report/telemetry/adapter/in/TelemetryReportResponse.java | HT: contract API |
| Telemetry.Daily | reporting_rate | DECIMAL | Có | vehicles_reporting/vehicles_total, 0–1, null total=0 | src/main/java/com/company/report/telemetry/adapter/in/TelemetryReportResponse.java | HT: contract API |
| Telemetry.Daily | avg_soh_pct | DECIMAL nullable | Có | SOH trung bình không null, đơn vị % | src/main/java/com/company/report/telemetry/adapter/in/TelemetryReportResponse.java | HT: contract API |
| Telemetry.Daily | vehicles_soh_below_80 | BIGINT / JSON number | Không | Số xe SOH <80%; biên 80 không tính | src/main/java/com/company/report/telemetry/adapter/in/TelemetryReportResponse.java | HT: contract API |
| Telemetry.Daily | vehicles_temp_alert | BIGINT / JSON number | Không | Số xe nhiệt cell >55°C; ngưỡng demo | src/main/java/com/company/report/telemetry/adapter/in/TelemetryReportResponse.java | HT: contract API |

### Telemetry.Vehicle

| Nhóm | Field | Kiểu | Nullable | Định nghĩa/quy tắc | Nguồn | Bằng chứng |
| --- | --- | --- | --- | --- | --- | --- |
| Telemetry.Vehicle | date | DATE / YYYY-MM-DD | Theo nguồn/contract; không suy từ kiểu Java | Ngày báo cáo +07 | src/main/java/com/company/report/telemetry/adapter/in/TelemetryReportResponse.java | HT: contract API |
| Telemetry.Vehicle | vehicle_id | BIGINT / JSON number | Không | ID xe, giữ chính xác BIGINT | src/main/java/com/company/report/telemetry/adapter/in/TelemetryReportResponse.java | HT: contract API |
| Telemetry.Vehicle | owning_tenant_path | TEXT | Theo nguồn/contract; không suy từ kiểu Java | Path sở hữu xe trong snapshot | src/main/java/com/company/report/telemetry/adapter/in/TelemetryReportResponse.java | HT: contract API |
| Telemetry.Vehicle | vin | TEXT | Theo nguồn/contract; không suy từ kiểu Java | VIN nguồn, có legacy ngắn; không ép tất cả 17 ký tự | src/main/java/com/company/report/telemetry/adapter/in/TelemetryReportResponse.java | HT: contract API |
| Telemetry.Vehicle | license_plate | TEXT | Có | Biển số; có thể null | src/main/java/com/company/report/telemetry/adapter/in/TelemetryReportResponse.java | HT: contract API |
| Telemetry.Vehicle | telemetry_revision | INTEGER nullable | Có | Revision metric từng xe/ngày, không phải dataset revision | src/main/java/com/company/report/telemetry/adapter/in/TelemetryReportResponse.java | HT: contract API |
| Telemetry.Vehicle | data_status | ENUM telemetry | Theo nguồn/contract; không suy từ kiểu Java | Status snapshot như OK/PARTIAL/MISSING/STALE hoặc enum nguồn được giữ | src/main/java/com/company/report/telemetry/adapter/in/TelemetryReportResponse.java | HT: contract API |
| Telemetry.Vehicle | odo_end_km | DECIMAL nullable | Có | ODO cuối ngày, km, nullable | src/main/java/com/company/report/telemetry/adapter/in/TelemetryReportResponse.java | HT: contract API |
| Telemetry.Vehicle | soh_pct_last | DECIMAL nullable | Có | SOH cuối ngày, %, nullable | src/main/java/com/company/report/telemetry/adapter/in/TelemetryReportResponse.java | HT: contract API |
| Telemetry.Vehicle | cell_temp_max_c | DECIMAL nullable | Có | Nhiệt cell cao nhất, °C, nullable | src/main/java/com/company/report/telemetry/adapter/in/TelemetryReportResponse.java | HT: contract API |
| Telemetry.Vehicle | silent_hours | DECIMAL nullable | Có | Số giờ không thấy bản tin tính đến cuối ngày; nullable | src/main/java/com/company/report/telemetry/adapter/in/TelemetryReportResponse.java | HT: contract API |
| Telemetry.Vehicle | job_run_id | UUID | Có | UUID lần build dữ liệu, nullable/che nếu ngoài scope | src/main/java/com/company/report/telemetry/adapter/in/TelemetryReportResponse.java | HT: contract API |

### Telemetry.Meta

| Nhóm | Field | Kiểu | Nullable | Định nghĩa/quy tắc | Nguồn | Bằng chứng |
| --- | --- | --- | --- | --- | --- | --- |
| Telemetry.Meta | data_as_of | TIMESTAMP có timezone | Có | Watermark dữ liệu, có thể null trước ledger đầu tiên | src/main/java/com/company/report/telemetry/adapter/in/TelemetryReportResponse.java | HT: contract API |
| Telemetry.Meta | generated_at | TIMESTAMP có timezone | Theo nguồn/contract; không suy từ kiểu Java | Thời điểm tạo response, khác watermark | src/main/java/com/company/report/telemetry/adapter/in/TelemetryReportResponse.java | HT: contract API |
| Telemetry.Meta | revision | BIGINT nullable | Có | Phiên bản dataset/projection; không phải telemetry_revision | src/main/java/com/company/report/telemetry/adapter/in/TelemetryReportResponse.java | HT: contract API |
| Telemetry.Meta | next_cursor | TEXT | Có | Cursor trang kế hoặc null | src/main/java/com/company/report/telemetry/adapter/in/TelemetryReportResponse.java | HT: contract API |
| Telemetry.Meta | read_transaction_started_at | TIMESTAMP có timezone | Theo nguồn/contract; không suy từ kiểu Java | Thời điểm bắt đầu snapshot đọc DB, không phải watermark | src/main/java/com/company/report/telemetry/adapter/in/TelemetryReportResponse.java | HT: contract API |
| Telemetry.Meta | source_versions | Map<String,String> | Theo nguồn/contract; không suy từ kiểu Java | Token lifecycle của Fleet/Telemetry | src/main/java/com/company/report/telemetry/adapter/in/TelemetryReportResponse.java | HT: contract API |
| Telemetry.Meta | rebuilding | BOOLEAN | Không | Nguồn đang build; daily vẫn có thể trả snapshot cũ có nhãn | src/main/java/com/company/report/telemetry/adapter/in/TelemetryReportResponse.java | HT: contract API |
| Telemetry.Meta | source_revisions | Map<String,Long> | Theo nguồn/contract; không suy từ kiểu Java | Counter ledger của hai nguồn | src/main/java/com/company/report/telemetry/adapter/in/TelemetryReportResponse.java | HT: contract API |
| Telemetry.Meta | projection | TEXT | Theo nguồn/contract; không suy từ kiểu Java | raw hoặc mv_telemetry_vehicle; giữ tính năng hiện có, không bắt buộc tối ưu mới | src/main/java/com/company/report/telemetry/adapter/in/TelemetryReportResponse.java | HT: contract API |

### identity.user_account

| Nhóm | Field | Kiểu | Nullable | Định nghĩa/quy tắc | Nguồn | Bằng chứng |
| --- | --- | --- | --- | --- | --- | --- |
| identity.user_account | id | BIGINT | Không | Khóa user; fixture synthetic, giữ chính xác | V1__source_schemas.sql; seed demo cần tuân thủ toàn bộ DDL | DL: schema; ĐX: dữ liệu và quy trình IDP demo |
| identity.user_account | username | TEXT | Không | Lower-case, unique theo DDL; không coi là password | V1__source_schemas.sql; seed demo cần tuân thủ toàn bộ DDL | DL: schema; ĐX: dữ liệu và quy trình IDP demo |
| identity.user_account | country_code | TEXT | Không | Mã 2 ký tự lower-case | V1__source_schemas.sql; seed demo cần tuân thủ toàn bộ DDL | DL: schema; ĐX: dữ liệu và quy trình IDP demo |
| identity.user_account | keycloak_sub | TEXT | Không | Schema yêu cầu; fixture synthetic, không chứng minh đã tích hợp Keycloak | V1__source_schemas.sql; seed demo cần tuân thủ toàn bộ DDL | DL: schema; ĐX: dữ liệu và quy trình IDP demo |
| identity.user_account | keycloak_realm | TEXT | Không | Unique cùng sub; realm demo theo seed | V1__source_schemas.sql; seed demo cần tuân thủ toàn bộ DDL | DL: schema; ĐX: dữ liệu và quy trình IDP demo |
| identity.user_account | email | TEXT | Có điều kiện | email hoặc phone theo CHECK nguồn; dùng địa chỉ synthetic | V1__source_schemas.sql; seed demo cần tuân thủ toàn bộ DDL | DL: schema; ĐX: dữ liệu và quy trình IDP demo |
| identity.user_account | phone | TEXT | Có điều kiện | email hoặc phone; không cần phone thật cho demo | V1__source_schemas.sql; seed demo cần tuân thủ toàn bộ DDL | DL: schema; ĐX: dữ liệu và quy trình IDP demo |
| identity.user_account | display_name | TEXT | Có | Tên hiển thị demo | V1__source_schemas.sql; seed demo cần tuân thủ toàn bộ DDL | DL: schema; ĐX: dữ liệu và quy trình IDP demo |
| identity.user_account | active | BOOLEAN | Không | Cờ nguồn; filter token hiện tại không tự kiểm tra | V1__source_schemas.sql; seed demo cần tuân thủ toàn bộ DDL | DL: schema; ĐX: dữ liệu và quy trình IDP demo |
| identity.user_account | first_login_at | TIMESTAMPTZ | Có | Dữ liệu báo cáo nếu có | V1__source_schemas.sql; seed demo cần tuân thủ toàn bộ DDL | DL: schema; ĐX: dữ liệu và quy trình IDP demo |
| identity.user_account | created_at | TIMESTAMPTZ | Không | Ngày tạo | V1__source_schemas.sql; seed demo cần tuân thủ toàn bộ DDL | DL: schema; ĐX: dữ liệu và quy trình IDP demo |
| identity.user_account | updated_at | TIMESTAMPTZ | Không | Ngày sửa | V1__source_schemas.sql; seed demo cần tuân thủ toàn bộ DDL | DL: schema; ĐX: dữ liệu và quy trình IDP demo |

### identity.tenant

| Nhóm | Field | Kiểu | Nullable | Định nghĩa/quy tắc | Nguồn | Bằng chứng |
| --- | --- | --- | --- | --- | --- | --- |
| identity.tenant | id | BIGINT | Không | Khóa node | V1__source_schemas.sql; seed demo cần tuân thủ toàn bộ DDL | DL: schema; ĐX: dữ liệu và quy trình IDP demo |
| identity.tenant | tenant_path | LTREE | Không | Đường dẫn cây, đối chiếu tên cột DDL thực tế trước seed | V1__source_schemas.sql; seed demo cần tuân thủ toàn bộ DDL | DL: schema; ĐX: dữ liệu và quy trình IDP demo |
| identity.tenant | organization_id | BIGINT | Có | Tổ chức liên kết | V1__source_schemas.sql; seed demo cần tuân thủ toàn bộ DDL | DL: schema; ĐX: dữ liệu và quy trình IDP demo |
| identity.tenant | parent_tenant_id | BIGINT | Có | Node cha; null root | V1__source_schemas.sql; seed demo cần tuân thủ toàn bộ DDL | DL: schema; ĐX: dữ liệu và quy trình IDP demo |
| identity.tenant | country_code | TEXT | Không | Mã quốc gia | V1__source_schemas.sql; seed demo cần tuân thủ toàn bộ DDL | DL: schema; ĐX: dữ liệu và quy trình IDP demo |

### identity.user_membership

| Nhóm | Field | Kiểu | Nullable | Định nghĩa/quy tắc | Nguồn | Bằng chứng |
| --- | --- | --- | --- | --- | --- | --- |
| identity.user_membership | id | BIGINT | Không | Khóa membership | V1__source_schemas.sql; seed demo cần tuân thủ toàn bộ DDL | DL: schema; ĐX: dữ liệu và quy trình IDP demo |
| identity.user_membership | user_account_id | BIGINT | Không | FK user | V1__source_schemas.sql; seed demo cần tuân thủ toàn bộ DDL | DL: schema; ĐX: dữ liệu và quy trình IDP demo |
| identity.user_membership | primary_tenant_id | BIGINT | Không | FK node | V1__source_schemas.sql; seed demo cần tuân thủ toàn bộ DDL | DL: schema; ĐX: dữ liệu và quy trình IDP demo |
| identity.user_membership | status | TEXT | Không | ACTIVE/SUSPENDED/EXPIRED | V1__source_schemas.sql; seed demo cần tuân thủ toàn bộ DDL | DL: schema; ĐX: dữ liệu và quy trình IDP demo |
| identity.user_membership | is_primary | BOOLEAN | Không | Cờ membership chính | V1__source_schemas.sql; seed demo cần tuân thủ toàn bộ DDL | DL: schema; ĐX: dữ liệu và quy trình IDP demo |
| identity.user_membership | active_from | TIMESTAMPTZ | Có | Đầu hiệu lực membership | V1__source_schemas.sql; seed demo cần tuân thủ toàn bộ DDL | DL: schema; ĐX: dữ liệu và quy trình IDP demo |
| identity.user_membership | active_until | TIMESTAMPTZ | Có | Cuối hiệu lực membership | V1__source_schemas.sql; seed demo cần tuân thủ toàn bộ DDL | DL: schema; ĐX: dữ liệu và quy trình IDP demo |

### authz.app_role

| Nhóm | Field | Kiểu | Nullable | Định nghĩa/quy tắc | Nguồn | Bằng chứng |
| --- | --- | --- | --- | --- | --- | --- |
| authz.app_role | role_code | TEXT | Không | PK; ADMIN/MANAGER/OPERATOR/VIEWER là giá trị ĐX, kiểm tra không xung đột role đã có | V1__source_schemas.sql; seed demo cần tuân thủ toàn bộ DDL | DL: schema; ĐX: dữ liệu và quy trình IDP demo |
| authz.app_role | name | TEXT | Không | Tên vai trò | V1__source_schemas.sql; seed demo cần tuân thủ toàn bộ DDL | DL: schema; ĐX: dữ liệu và quy trình IDP demo |
| authz.app_role | description | TEXT | Không | Mô tả | V1__source_schemas.sql; seed demo cần tuân thủ toàn bộ DDL | DL: schema; ĐX: dữ liệu và quy trình IDP demo |
| authz.app_role | tier | role_tier_enum | Không | SYSTEM/BIZ_TYPE/BIZ_INSTANCE theo schema; role SYSTEM có biz_type_id null | V1__source_schemas.sql; seed demo cần tuân thủ toàn bộ DDL | DL: schema; ĐX: dữ liệu và quy trình IDP demo |
| authz.app_role | biz_type_id | TEXT | Có điều kiện | Bắt buộc với tier nghiệp vụ theo CHECK | V1__source_schemas.sql; seed demo cần tuân thủ toàn bộ DDL | DL: schema; ĐX: dữ liệu và quy trình IDP demo |
| authz.app_role | deprecated | BOOLEAN | Không | Không dùng role bị loại bỏ cho assignment mới | V1__source_schemas.sql; seed demo cần tuân thủ toàn bộ DDL | DL: schema; ĐX: dữ liệu và quy trình IDP demo |
| authz.app_role | owner_tenant_path | LTREE | Có | Path chủ role nếu có | V1__source_schemas.sql; seed demo cần tuân thủ toàn bộ DDL | DL: schema; ĐX: dữ liệu và quy trình IDP demo |

### authz.permission

| Nhóm | Field | Kiểu | Nullable | Định nghĩa/quy tắc | Nguồn | Bằng chứng |
| --- | --- | --- | --- | --- | --- | --- |
| authz.permission | permission_code | TEXT | Không | PK, format namespace:resource:action; write dùng report:error-case:write | V1__source_schemas.sql; seed demo cần tuân thủ toàn bộ DDL | DL: schema; ĐX: dữ liệu và quy trình IDP demo |
| authz.permission | namespace | TEXT | Không | Ví dụ report | V1__source_schemas.sql; seed demo cần tuân thủ toàn bộ DDL | DL: schema; ĐX: dữ liệu và quy trình IDP demo |
| authz.permission | resource | TEXT | Không | Ví dụ error-case | V1__source_schemas.sql; seed demo cần tuân thủ toàn bộ DDL | DL: schema; ĐX: dữ liệu và quy trình IDP demo |
| authz.permission | action | TEXT | Không | Ví dụ write | V1__source_schemas.sql; seed demo cần tuân thủ toàn bộ DDL | DL: schema; ĐX: dữ liệu và quy trình IDP demo |
| authz.permission | name | TEXT | Không | Nhãn quyền | V1__source_schemas.sql; seed demo cần tuân thủ toàn bộ DDL | DL: schema; ĐX: dữ liệu và quy trình IDP demo |
| authz.permission | description | TEXT | Không | Mô tả quyền | V1__source_schemas.sql; seed demo cần tuân thủ toàn bộ DDL | DL: schema; ĐX: dữ liệu và quy trình IDP demo |
| authz.permission | deprecated | BOOLEAN | Không | Trạng thái danh mục | V1__source_schemas.sql; seed demo cần tuân thủ toàn bộ DDL | DL: schema; ĐX: dữ liệu và quy trình IDP demo |

### authz.user_role_assignment

| Nhóm | Field | Kiểu | Nullable | Định nghĩa/quy tắc | Nguồn | Bằng chứng |
| --- | --- | --- | --- | --- | --- | --- |
| authz.user_role_assignment | id | BIGINT | Không | PK assignment | V1__source_schemas.sql; seed demo cần tuân thủ toàn bộ DDL | DL: schema; ĐX: dữ liệu và quy trình IDP demo |
| authz.user_role_assignment | user_account_id | BIGINT | Không | FK user | V1__source_schemas.sql; seed demo cần tuân thủ toàn bộ DDL | DL: schema; ĐX: dữ liệu và quy trình IDP demo |
| authz.user_role_assignment | role_code | TEXT | Không | FK app_role | V1__source_schemas.sql; seed demo cần tuân thủ toàn bộ DDL | DL: schema; ĐX: dữ liệu và quy trình IDP demo |
| authz.user_role_assignment | country_code | TEXT | Không | Quốc gia lower-case | V1__source_schemas.sql; seed demo cần tuân thủ toàn bộ DDL | DL: schema; ĐX: dữ liệu và quy trình IDP demo |
| authz.user_role_assignment | scope_node | LTREE | Không | Node grant đọc; khác tên scope_path query | V1__source_schemas.sql; seed demo cần tuân thủ toàn bộ DDL | DL: schema; ĐX: dữ liệu và quy trình IDP demo |
| authz.user_role_assignment | scope_tenant_id | BIGINT | Có | FK tenant nếu gắn | V1__source_schemas.sql; seed demo cần tuân thủ toàn bộ DDL | DL: schema; ĐX: dữ liệu và quy trình IDP demo |
| authz.user_role_assignment | scope_mode | TEXT | Không | SELF_ONLY/SELF_AND_CHILDREN/GLOBAL | V1__source_schemas.sql; seed demo cần tuân thủ toàn bộ DDL | DL: schema; ĐX: dữ liệu và quy trình IDP demo |
| authz.user_role_assignment | active | BOOLEAN | Không | true và chưa revoke mới đọc | V1__source_schemas.sql; seed demo cần tuân thủ toàn bộ DDL | DL: schema; ĐX: dữ liệu và quy trình IDP demo |
| authz.user_role_assignment | effective_from | TIMESTAMPTZ | Không | Bao gồm mốc bắt đầu | V1__source_schemas.sql; seed demo cần tuân thủ toàn bộ DDL | DL: schema; ĐX: dữ liệu và quy trình IDP demo |
| authz.user_role_assignment | effective_until | TIMESTAMPTZ | Có | Loại trừ mốc kết thúc; null không hết hạn | V1__source_schemas.sql; seed demo cần tuân thủ toàn bộ DDL | DL: schema; ĐX: dữ liệu và quy trình IDP demo |
| authz.user_role_assignment | assigned_by | BIGINT | Có | Người cấp | V1__source_schemas.sql; seed demo cần tuân thủ toàn bộ DDL | DL: schema; ĐX: dữ liệu và quy trình IDP demo |
| authz.user_role_assignment | revoked_by | BIGINT | Có | Người thu hồi | V1__source_schemas.sql; seed demo cần tuân thủ toàn bộ DDL | DL: schema; ĐX: dữ liệu và quy trình IDP demo |
| authz.user_role_assignment | revoked_at | TIMESTAMPTZ | Có điều kiện | Bắt buộc khi active=false theo CHECK | V1__source_schemas.sql; seed demo cần tuân thủ toàn bộ DDL | DL: schema; ĐX: dữ liệu và quy trình IDP demo |

### authz.user_permission_grant

| Nhóm | Field | Kiểu | Nullable | Định nghĩa/quy tắc | Nguồn | Bằng chứng |
| --- | --- | --- | --- | --- | --- | --- |
| authz.user_permission_grant | id | BIGINT | Không | PK direct grant | V1__source_schemas.sql; seed demo cần tuân thủ toàn bộ DDL | DL: schema; ĐX: dữ liệu và quy trình IDP demo |
| authz.user_permission_grant | user_account_id | BIGINT | Không | FK user | V1__source_schemas.sql; seed demo cần tuân thủ toàn bộ DDL | DL: schema; ĐX: dữ liệu và quy trình IDP demo |
| authz.user_permission_grant | country_code | TEXT | Không | Country phải khớp root scope | V1__source_schemas.sql; seed demo cần tuân thủ toàn bộ DDL | DL: schema; ĐX: dữ liệu và quy trình IDP demo |
| authz.user_permission_grant | permission_code | TEXT | Không | FK permission | V1__source_schemas.sql; seed demo cần tuân thủ toàn bộ DDL | DL: schema; ĐX: dữ liệu và quy trình IDP demo |
| authz.user_permission_grant | effect | TEXT | Không | ALLOW/DENY; DENY thắng | V1__source_schemas.sql; seed demo cần tuân thủ toàn bộ DDL | DL: schema; ĐX: dữ liệu và quy trình IDP demo |
| authz.user_permission_grant | scope_tenant_path | LTREE | Không | Subtree áp dụng grant write | V1__source_schemas.sql; seed demo cần tuân thủ toàn bộ DDL | DL: schema; ĐX: dữ liệu và quy trình IDP demo |
| authz.user_permission_grant | granted_by | BIGINT | Không | Actor cấp; FK user | V1__source_schemas.sql; seed demo cần tuân thủ toàn bộ DDL | DL: schema; ĐX: dữ liệu và quy trình IDP demo |
| authz.user_permission_grant | granted_at | TIMESTAMPTZ | Không | Thời điểm cấp | V1__source_schemas.sql; seed demo cần tuân thủ toàn bộ DDL | DL: schema; ĐX: dữ liệu và quy trình IDP demo |
| authz.user_permission_grant | active | BOOLEAN | Không | Trạng thái grant | V1__source_schemas.sql; seed demo cần tuân thủ toàn bộ DDL | DL: schema; ĐX: dữ liệu và quy trình IDP demo |
| authz.user_permission_grant | revoked_at | TIMESTAMPTZ | Có điều kiện | active=false cần revoked_at; không có effective_until | V1__source_schemas.sql; seed demo cần tuân thủ toàn bộ DDL | DL: schema; ĐX: dữ liệu và quy trình IDP demo |

### Request chung

| Nhóm | Field | Kiểu | Nullable | Định nghĩa/quy tắc | Nguồn | Bằng chứng |
| --- | --- | --- | --- | --- | --- | --- |
| Request chung | scope_path | LTREE/string | Không | Bắt buộc kể cả GLOBAL; chỉ thu hẹp scope | Controller/contract route hiện có | HT |

### Request ngày

| Nhóm | Field | Kiểu | Nullable | Định nghĩa/quy tắc | Nguồn | Bằng chứng |
| --- | --- | --- | --- | --- | --- | --- |
| Request ngày | date | DATE | Không | Ngày +07; không convert date-only sang UTC | Controller/contract route hiện có | HT |

### Request lỗi

| Nhóm | Field | Kiểu | Nullable | Định nghĩa/quy tắc | Nguồn | Bằng chứng |
| --- | --- | --- | --- | --- | --- | --- |
| Request lỗi | from | ISO timestamp | Không | Đầu [from,to), có timezone | Controller/contract route hiện có | HT |
| Request lỗi | to | ISO timestamp | Không | Cuối loại trừ; tối đa 31 ngày | Controller/contract route hiện có | HT |

### Request paging

| Nhóm | Field | Kiểu | Nullable | Định nghĩa/quy tắc | Nguồn | Bằng chứng |
| --- | --- | --- | --- | --- | --- | --- |
| Request paging | cursor | Opaque string | Có | Do server cấp; đổi filter/version thì đọc lại | Controller/contract route hiện có | HT |
| Request paging | limit/page_size | INTEGER | Có | 1..200 theo tên param từng route; không dùng nhầm | Controller/contract route hiện có | HT |

### PATCH case

| Nhóm | Field | Kiểu | Nullable | Định nghĩa/quy tắc | Nguồn | Bằng chứng |
| --- | --- | --- | --- | --- | --- | --- |
| PATCH case | Idempotency-Key | UUID header | Không | Khóa chống trùng lệnh | Controller/contract route hiện có | HT |
| PATCH case | status | ENUM | Không | Trạng thái đích hợp lifecycle | Controller/contract route hiện có | HT |
| PATCH case | assignee_user_id | TEXT | Có | Bỏ qua giữ nguyên; null xóa; không đổi kiểu hiện có | Controller/contract route hiện có | HT |
| PATCH case | resolution_note | TEXT | Có | Bỏ qua giữ nguyên; null xóa | Controller/contract route hiện có | HT |

### Auth header

| Nhóm | Field | Kiểu | Nullable | Định nghĩa/quy tắc | Nguồn | Bằng chứng |
| --- | --- | --- | --- | --- | --- | --- |
| Auth header | Authorization | Bearer credential | Không | Không đưa giá trị token vào tài liệu/file dữ liệu | Controller/contract route hiện có | HT |

## 4. Trường không cần làm trong MVP

Không yêu cầu thiết kế bảng charging_session, work_order, expense, inspection, inventory hoặc reservation. Không bắt buộc parse 102 trường raw telemetry; dùng dữ liệu chuẩn hóa và job đã có. Pin SOC/điện áp/dòng latest trong sample chỉ dùng tham khảo nếu chưa có endpoint đáp ứng, không tự thêm vào response telemetry daily/vehicles. Giữ mã nguồn hiện có, không xóa bảng/cột chỉ vì BRD đã thu gọn.

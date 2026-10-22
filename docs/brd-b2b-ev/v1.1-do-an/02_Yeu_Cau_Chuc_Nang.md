# Yêu cầu chức năng MVP sáu phân hệ

Phiên bản 1.1 · Ngày 22/10/2026 · Phạm vi đồ án sinh viên · Dự thảo

## 1. Cách đọc

Các yêu cầu dưới đây đều bắt buộc trong MVP. “Bắt buộc” không đồng nghĩa phải viết lại phần đã có: ưu tiên chạy, đối soát và chứng minh bằng demo. Mọi thao tác quản trị IDP có thể thực hiện bằng seed/script có kiểm soát, không yêu cầu thêm màn hình.

## FR-FLT-01 — Xem tổng quan đội xe

| Nội dung | Đặc tả |
| --- | --- |
| Phân hệ | Fleet Overview |
| Tác nhân | Người xem báo cáo |
| Tiền điều kiện | Token hợp lệ; có scope; ngày đã nạp dữ liệu |
| Luồng chính | Chọn ngày/scope → tải số xe theo trạng thái, gán tài xế và active_rate |
| Quy tắc/ngoại lệ | Tổng xe gồm OPERATIONAL/MAINTENANCE/RETIRED; không cộng cha/con; rate thang 0–1 |
| Kết quả chấp nhận | Tổng trạng thái và assigned+unassigned bằng total; zero denominator trả null |
| Nguồn/bằng chứng | FleetOverviewController; FleetOverviewResponse; docs/data-dictionary-j1.md |


## FR-FLT-02 — Xem danh sách xe theo snapshot

| Nội dung | Đặc tả |
| --- | --- |
| Phân hệ | Fleet Overview |
| Tác nhân | Người xem báo cáo |
| Tiền điều kiện | Có snapshot và scope được phép |
| Luồng chính | Từ tổng quan → danh sách xe → lọc trạng thái → trang kế |
| Quy tắc/ngoại lệ | Giữ ID chính xác; plate/driver có thể null; filter/limit theo API |
| Kết quả chấp nhận | Đúng xe/ngày/scope; không lặp/bỏ dòng khi dữ liệu ổn định |
| Nguồn/bằng chứng | VehicleListController; VehicleListService |


## FR-FLT-03 — Xem biến động và xe chưa gán

| Nội dung | Đặc tả |
| --- | --- |
| Phân hệ | Fleet Overview |
| Tác nhân | Người xem báo cáo |
| Tiền điều kiện | Có dữ liệu D, có hoặc thiếu D−1/D−7 |
| Luồng chính | Xem added/removed 1d/7d và unassigned_over_7d |
| Quy tắc/ngoại lệ | Hiệu tập ID theo scope từng ngày; chưa gán dùng >7, thiếu mốc trả null |
| Kết quả chấp nhận | Chuyển nội bộ không làm tăng tổng scope cha; số thiếu mốc không bị đổi 0 |
| Nguồn/bằng chứng | decision 006/008; FleetDailyRollup |


## FR-ORG-01 — Xem thống kê tổ chức

| Nội dung | Đặc tả |
| --- | --- |
| Phân hệ | Organization/User |
| Tác nhân | Người xem báo cáo |
| Tiền điều kiện | Scope bao phủ root của organization |
| Luồng chính | Chọn ngày/scope → xem số tenant/branch/vehicle/driver/user |
| Quy tắc/ngoại lệ | Số liệu org là toàn tổ chức; scope nhánh không được thấy tổng toàn org; không ép kết quả rỗng thành 0 |
| Kết quả chấp nhận | Thống kê khớp snapshot; org ngoài scope không xuất hiện |
| Nguồn/bằng chứng | OrgOverviewController; OrgOverview domain |


## FR-ORG-02 — Xem danh sách người dùng

| Nội dung | Đặc tả |
| --- | --- |
| Phân hệ | Organization/User |
| Tác nhân | Người xem báo cáo |
| Tiền điều kiện | Có snapshot user theo ngày |
| Luồng chính | Chọn scope/ngày → lọc role/never_logged_in → phân trang |
| Quy tắc/ngoại lệ | Chỉ hiện ID, email_domain, trạng thái, role_codes và thời gian đăng nhập theo response; không tự thêm email đầy đủ |
| Kết quả chấp nhận | Đúng filter; user ngoài scope không hiện; null thời gian đăng nhập được giữ |
| Nguồn/bằng chứng | UserListController; PostgresUserListQueryAdapter |


## FR-ORG-03 — Hiểu trạng thái sử dụng tài khoản

| Nội dung | Đặc tả |
| --- | --- |
| Phân hệ | Organization/User |
| Tác nhân | Quản lý tổ chức |
| Tiền điều kiện | Có dữ liệu nguồn và nhãn hạn chế lịch sử |
| Luồng chính | Xem active/never_logged_in, role và membership của người dùng |
| Quy tắc/ngoại lệ | account_active khác membership_status; logged_in_7d_count có thể null vì nguồn thiếu last_login; không tự dựng lịch sử |
| Kết quả chấp nhận | Giao diện/API không đánh đồng null với chưa đăng nhập hoặc 0 ngày |
| Nguồn/bằng chứng | OrgOverview domain; docs/data-dictionary-j1.md |


## FR-ERR-01 — Báo cáo request và lỗi theo giờ

| Nội dung | Đặc tả |
| --- | --- |
| Phân hệ | Error Report |
| Tác nhân | Người xem báo cáo |
| Tiền điều kiện | Có fixture ops.request_log đã công bố |
| Luồng chính | Chọn from/to/scope → xem total,error rate,4xx,5xx,timeout và p95 |
| Quy tắc/ngoại lệ | [from,to) tối đa 31 ngày; bucket +07; lỗi gồm TIMEOUT dù HTTP status 0; rate thang 0–100 |
| Kết quả chấp nhận | Số lỗi và denominator đúng scope; p95 từ duration thô, không trung bình percentile |
| Nguồn/bằng chứng | RequestReportController; docs/w5-request-report-query-contract.md |


## FR-ERR-02 — Xem nhóm lỗi phổ biến

| Nội dung | Đặc tả |
| --- | --- |
| Phân hệ | Error Report |
| Tác nhân | Người xem báo cáo |
| Tiền điều kiện | Có request lỗi và scope |
| Luồng chính | Lọc component/route → xem Top Errors |
| Quy tắc/ngoại lệ | Group component/route/category/code; denominator gồm mọi request của component/route; limit 1..100 |
| Kết quả chấp nhận | SUCCESS-only không sinh nhóm lỗi; category/code null theo contract |
| Nguồn/bằng chứng | PostgresRequestReportReader; RequestReportResponse |


## FR-ERR-03 — Phân biệt không có lỗi và chưa có log

| Nội dung | Đặc tả |
| --- | --- |
| Phân hệ | Error Report |
| Tác nhân | Người xem báo cáo |
| Tiền điều kiện | Nguồn log có nhãn demo |
| Luồng chính | Chọn kỳ có request thành công, kỳ không có request và thử lỗi DB |
| Quy tắc/ngoại lệ | Fixture là dữ liệu minh họa; chưa xây collector log production; list rỗng không chứng minh hệ thống vận hành tốt |
| Kết quả chấp nhận | Kỳ không request trả data rỗng; DB lỗi trả 503; hiển thị nguồn demo rõ |
| Nguồn/bằng chứng | docs/w5-request-report-query-contract.md |


## FR-ACT-01 — Tra cứu danh sách ca lỗi

| Nội dung | Đặc tả |
| --- | --- |
| Phân hệ | Action List |
| Tác nhân | Người xem báo cáo |
| Tiền điều kiện | Có case theo scope |
| Luồng chính | Lọc status/severity/component/assignee → sort → phân trang |
| Quy tắc/ngoại lệ | Page_size 1..200; mặc định nhóm ca mở; actor/quyền do server; case không tenant không lộ ngoài quyền |
| Kết quả chấp nhận | Trả đúng filter; cursor đổi context/version yêu cầu đọc lại |
| Nguồn/bằng chứng | ActionListController; docs/w5-action-list-query-contract.md |


## FR-ACT-02 — Nhận và xử lý ca lỗi

| Nội dung | Đặc tả |
| --- | --- |
| Phân hệ | Action List |
| Tác nhân | Nhân viên xử lý lỗi |
| Tiền điều kiện | Có quyền đọc scope và report:error-case:write phủ tenant thật |
| Luồng chính | Chọn case → ACKNOWLEDGED/IN_PROGRESS → cập nhật assignee/note → RESOLVED/WONT_FIX |
| Quy tắc/ngoại lệ | Theo ErrorCaseStatus; actor lấy server; không tự PATCH sang NEW/REOPENED hoặc sửa case đóng |
| Kết quả chấp nhận | Chuyển hợp lệ lưu đúng; chuyển sai 409; thiếu quyền 403 |
| Nguồn/bằng chứng | ActionListWriteController; ErrorCaseStatus; PermissionChecker |


## FR-ACT-03 — Chống gửi lặp và lưu vết xử lý

| Nội dung | Đặc tả |
| --- | --- |
| Phân hệ | Action List |
| Tác nhân | Nhân viên xử lý lỗi |
| Tiền điều kiện | Có case và UUID Idempotency-Key |
| Luồng chính | PATCH → retry cùng body/key → xem kết quả và audit |
| Quy tắc/ngoại lệ | Cùng lệnh không thêm tác động; khác body cùng key trả 409; data/audit/ledger atomic; retry kiểm tra quyền lại |
| Kết quả chấp nhận | Không nhân audit/revision do retry; rollback không ghi dở |
| Nguồn/bằng chứng | docs/w5-action-list-query-contract.md; V20/V24 |


## FR-ACT-04 — Xuất danh sách ca lỗi CSV

| Nội dung | Đặc tả |
| --- | --- |
| Phân hệ | Action List |
| Tác nhân | Người xem báo cáo |
| Tiền điều kiện | Có quyền đọc scope |
| Luồng chính | Chọn filter → xuất CSV → đối chiếu số dòng |
| Quy tắc/ngoại lệ | Dùng cùng quyền/filter; cap mặc định 10.000 dòng/8 MiB; không cắt cụt; null thành ô trống |
| Kết quả chấp nhận | CSV đúng manifest; vượt cap báo lỗi; chuỗi formula được xử lý theo renderer |
| Nguồn/bằng chứng | ActionListCsvController; ActionListCsvRenderer |


## FR-TEL-01 — Xem telemetry tổng hợp theo ngày

| Nội dung | Đặc tả |
| --- | --- |
| Phân hệ | Telemetry |
| Tác nhân | Người xem báo cáo |
| Tiền điều kiện | Fleet snapshot là mẫu số; chọn date/scope |
| Luồng chính | Xem total/reporting/silent/missing/reporting_rate/avg SOH/cảnh báo |
| Quy tắc/ngoại lệ | MVP dùng /telemetry/daily; rate 0–1; reporting đếm row latest hợp quyền kể cả MISSING; không dùng expected sample như cùng định nghĩa |
| Kết quả chấp nhận | Mẫu số bằng Fleet; total=0 rate null; labels giải thích reporting khác missing |
| Nguồn/bằng chứng | TelemetryReportController; docs/w5-telemetry-query-contract.md |


## FR-TEL-02 — Xem xe và tình trạng dữ liệu

| Nội dung | Đặc tả |
| --- | --- |
| Phân hệ | Telemetry |
| Tác nhân | Người xem báo cáo |
| Tiền điều kiện | Có Fleet snapshot, telemetry có thể thiếu |
| Luồng chính | Chọn data_status → xem vehicle ID,VIN,plate,ODO,SOH,nhiệt,silent_hours và trang kế |
| Quy tắc/ngoại lệ | Latest revision toàn cục trước lọc quyền; latest ngoài scope che metric/revision/lineage, không dùng bản cũ |
| Kết quả chấp nhận | Không rò dữ liệu chuyển tenant; null không tự thành 0; trạng thái được giữ |
| Nguồn/bằng chứng | TelemetryReportResponse.Vehicle; PostgresTelemetryDayQueryAdapter |


## FR-TEL-03 — Xem cảnh báo và độ mới dữ liệu

| Nội dung | Đặc tả |
| --- | --- |
| Phân hệ | Telemetry |
| Tác nhân | Người xem báo cáo |
| Tiền điều kiện | Có dữ liệu pin hoặc giá trị null |
| Luồng chính | Xem count SOH<80,nhiệt>55 và data_as_of/rebuilding |
| Quy tắc/ngoại lệ | 80,0 và 55,0 không vượt; 79,9 và 55,1 có; ngưỡng là demo; latest battery không đủ lịch sử SOH |
| Kết quả chấp nhận | Count đúng biên; phân biệt generated_at và data_as_of; không tự dựng SOH ngày cũ |
| Nguồn/bằng chứng | TelemetryDay contract; sample README; TelemetryReportResponse |


## FR-TEL-04 — Kiểm chứng một tình huống dữ liệu đến muộn

| Nội dung | Đặc tả |
| --- | --- |
| Phân hệ | Telemetry |
| Tác nhân | Sinh viên vận hành demo |
| Tiền điều kiện | Môi trường kiểm thử riêng; fixture 28/09 và correction |
| Luồng chính | Build revision ban đầu → nạp correction qua công cụ có sẵn → rebuild → đọc lại |
| Quy tắc/ngoại lệ | Pipeline/replay là công cụ chuẩn bị demo; không xây màn hình điều phối job hoặc ingest thiết bị thực |
| Kết quả chấp nhận | Fixture 28/09 chuyển PARTIAL/4 chuyến sang OK/36km/5 chuyến theo mẫu; API daily đối chiếu theo contract riêng |
| Nguồn/bằng chứng | ground_truth/edge_cases.json; docs/w5-telemetry-query-contract.md |


## FR-IDP-01 — Nhận diện người gọi bằng tài khoản demo

| Nội dung | Đặc tả |
| --- | --- |
| Phân hệ | IDP |
| Tác nhân | Người dùng demo |
| Tiền điều kiện | Có user và token cá nhân cấu hình server |
| Luồng chính | Gửi bearer → server map user_account_id → resolve grants → gọi báo cáo |
| Quy tắc/ngoại lệ | Tái dùng REPORT_API_TOKENS; không xây IdP/Keycloak server/SSO/password mới; thiếu/sai token 401 |
| Kết quả chấp nhận | Caller không thể tự chọn actor/grants bằng query/body; không ghi token vào tài liệu/log |
| Nguồn/bằng chứng | ReportCallerFilter; application.yml |


## FR-IDP-02 — Quản lý bộ vai trò cố định và scope

| Nội dung | Đặc tả |
| --- | --- |
| Phân hệ | IDP |
| Tác nhân | Quản trị demo |
| Tiền điều kiện | Có bốn role mẫu và user/tenant tham chiếu hợp lệ |
| Luồng chính | Dùng script/fixture có kiểm soát để gán role,scope_mode và thời hạn; đọc lại kết quả |
| Quy tắc/ngoại lệ | ADMIN/MANAGER/OPERATOR/VIEWER là đề xuất; tận dụng app_role/user_role_assignment; không làm role designer hay giao diện CRUD IDP |
| Kết quả chấp nhận | Role/grant không vượt scope được giao; SELF_ONLY và SELF_AND_CHILDREN có demo riêng |
| Nguồn/bằng chứng | PDF BRD-17/mục 5; authz.app_role/user_role_assignment; ĐX script quản trị |


## FR-IDP-03 — Cấp hoặc thu hồi quyền xử lý lỗi

| Nội dung | Đặc tả |
| --- | --- |
| Phân hệ | IDP |
| Tác nhân | Quản trị demo |
| Tiền điều kiện | User có role và scope đọc; grant ghi được cấp riêng |
| Luồng chính | Cấp ALLOW write theo scope → thử PATCH → thu hồi hoặc thêm DENY → thử lại |
| Quy tắc/ngoại lệ | Reader hiện tại đọc user_permission_grant, không tự suy write từ role_code; role OPERATOR không thay thế write grant; DENY thắng ALLOW |
| Kết quả chấp nhận | Viewer không ghi; Operator có grant ghi được; revoke/DENY chặn request tiếp theo; lưu bằng chứng thay đổi |
| Nguồn/bằng chứng | PostgresPermissionGrantReader; PermissionChecker; PDF nguyên tắc quyền tối thiểu |


## FR-IDP-04 — Cách ly và chứng minh quyền của từng vai trò

| Nội dung | Đặc tả |
| --- | --- |
| Phân hệ | IDP |
| Tác nhân | Người dùng demo/QA |
| Tiền điều kiện | Bộ user synthetic, scope cha/con và hai nhánh |
| Luồng chính | Gọi năm nhóm báo cáo và CSV/PATCH bằng các account mẫu |
| Quy tắc/ngoại lệ | Mọi read route hiện dùng scope grant, chưa có read permission riêng từng module; chọn scope chỉ thu hẹp; kiểm quyền trên API |
| Kết quả chấp nhận | 403 ngoài scope; không dùng ẩn nút làm bảo mật; GLOBAL vẫn chọn scope; lưu ma trận actual |
| Nguồn/bằng chứng | PostgresScopeGrantReader; ScopeAccess; PDF BRD-17 |

# Kế hoạch UAT và truy vết yêu cầu MVP

Phiên bản 1.1 · Ngày 22/10/2026 · Phạm vi đồ án sinh viên · Dự thảo

## 1. Quy mô và điều kiện nghiệm thu

Mọi kịch bản dưới đây chưa thực thi tại lúc biên soạn. Mỗi requirement có một ca chính; các ca bổ sung tập trung quyền, số liệu và xử lý lặp. Không bắt buộc viết bộ E2E frontend hoặc kiểm thử hệ thống doanh nghiệp. Dùng lại unit/integration tests trong repo khi phù hợp, nhưng kết quả UAT vẫn cần actual và bằng chứng của phiên bản nộp.

Đầu vào: DB demo riêng; dữ liệu và path nhất quán; năm profile tài khoản synthetic; backend chạy; API client và dashboard sẵn; ghi commit/config/timezone/dataset. Nếu fixture thiếu tham chiếu, sửa bộ nạp trên môi trường riêng trước demo, không tự kết luận nguồn UAT sai.

Tiêu chí ra: sáu phân hệ có minh chứng; tất cả yêu cầu bắt buộc và ca quyền/tính đúng trọng yếu đạt; không còn lỗi rò quyền hoặc sửa case trái phép; trường hợp hạn chế khác được ghi rõ và giảng viên chấp nhận. Không đánh dấu pass trước khi thực hiện. Nộp hướng dẫn tái lập và danh sách hạn chế.

## 2. Danh sách UAT

| Case | Yêu cầu | Tiền điều kiện | Bước | Expected | Ưu tiên | Trạng thái | Bằng chứng cần điền |
| --- | --- | --- | --- | --- | --- | --- | --- |
| UAT-FLT-01 | FR-FLT-01 | Token hợp lệ; có scope; ngày đã nạp dữ liệu | Chọn ngày/scope → tải số xe theo trạng thái, gán tài xế và active_rate | Tổng trạng thái và assigned+unassigned bằng total; zero denominator trả null | Bắt buộc | Chưa thực thi | Điền actual; response/ảnh/query/audit; commit/dataset/ngày test |
| UAT-FLT-02 | FR-FLT-02 | Có snapshot và scope được phép | Từ tổng quan → danh sách xe → lọc trạng thái → trang kế | Đúng xe/ngày/scope; không lặp/bỏ dòng khi dữ liệu ổn định | Bắt buộc | Chưa thực thi | Điền actual; response/ảnh/query/audit; commit/dataset/ngày test |
| UAT-FLT-03 | FR-FLT-03 | Có dữ liệu D, có hoặc thiếu D−1/D−7 | Xem added/removed 1d/7d và unassigned_over_7d | Chuyển nội bộ không làm tăng tổng scope cha; số thiếu mốc không bị đổi 0 | Bắt buộc | Chưa thực thi | Điền actual; response/ảnh/query/audit; commit/dataset/ngày test |
| UAT-ORG-01 | FR-ORG-01 | Scope bao phủ root của organization | Chọn ngày/scope → xem số tenant/branch/vehicle/driver/user | Thống kê khớp snapshot; org ngoài scope không xuất hiện | Bắt buộc | Chưa thực thi | Điền actual; response/ảnh/query/audit; commit/dataset/ngày test |
| UAT-ORG-02 | FR-ORG-02 | Có snapshot user theo ngày | Chọn scope/ngày → lọc role/never_logged_in → phân trang | Đúng filter; user ngoài scope không hiện; null thời gian đăng nhập được giữ | Bắt buộc | Chưa thực thi | Điền actual; response/ảnh/query/audit; commit/dataset/ngày test |
| UAT-ORG-03 | FR-ORG-03 | Có dữ liệu nguồn và nhãn hạn chế lịch sử | Xem active/never_logged_in, role và membership của người dùng | Giao diện/API không đánh đồng null với chưa đăng nhập hoặc 0 ngày | Bắt buộc | Chưa thực thi | Điền actual; response/ảnh/query/audit; commit/dataset/ngày test |
| UAT-ERR-01 | FR-ERR-01 | Có fixture ops.request_log đã công bố | Chọn from/to/scope → xem total,error rate,4xx,5xx,timeout và p95 | Số lỗi và denominator đúng scope; p95 từ duration thô, không trung bình percentile | Bắt buộc | Chưa thực thi | Điền actual; response/ảnh/query/audit; commit/dataset/ngày test |
| UAT-ERR-02 | FR-ERR-02 | Có request lỗi và scope | Lọc component/route → xem Top Errors | SUCCESS-only không sinh nhóm lỗi; category/code null theo contract | Bắt buộc | Chưa thực thi | Điền actual; response/ảnh/query/audit; commit/dataset/ngày test |
| UAT-ERR-03 | FR-ERR-03 | Nguồn log có nhãn demo | Chọn kỳ có request thành công, kỳ không có request và thử lỗi DB | Kỳ không request trả data rỗng; DB lỗi trả 503; hiển thị nguồn demo rõ | Bắt buộc | Chưa thực thi | Điền actual; response/ảnh/query/audit; commit/dataset/ngày test |
| UAT-ACT-01 | FR-ACT-01 | Có case theo scope | Lọc status/severity/component/assignee → sort → phân trang | Trả đúng filter; cursor đổi context/version yêu cầu đọc lại | Bắt buộc | Chưa thực thi | Điền actual; response/ảnh/query/audit; commit/dataset/ngày test |
| UAT-ACT-02 | FR-ACT-02 | Có quyền đọc scope và report:error-case:write phủ tenant thật | Chọn case → ACKNOWLEDGED/IN_PROGRESS → cập nhật assignee/note → RESOLVED/WONT_FIX | Chuyển hợp lệ lưu đúng; chuyển sai 409; thiếu quyền 403 | Bắt buộc | Chưa thực thi | Điền actual; response/ảnh/query/audit; commit/dataset/ngày test |
| UAT-ACT-03 | FR-ACT-03 | Có case và UUID Idempotency-Key | PATCH → retry cùng body/key → xem kết quả và audit | Không nhân audit/revision do retry; rollback không ghi dở | Bắt buộc | Chưa thực thi | Điền actual; response/ảnh/query/audit; commit/dataset/ngày test |
| UAT-ACT-04 | FR-ACT-04 | Có quyền đọc scope | Chọn filter → xuất CSV → đối chiếu số dòng | CSV đúng manifest; vượt cap báo lỗi; chuỗi formula được xử lý theo renderer | Bắt buộc | Chưa thực thi | Điền actual; response/ảnh/query/audit; commit/dataset/ngày test |
| UAT-TEL-01 | FR-TEL-01 | Fleet snapshot là mẫu số; chọn date/scope | Xem total/reporting/silent/missing/reporting_rate/avg SOH/cảnh báo | Mẫu số bằng Fleet; total=0 rate null; labels giải thích reporting khác missing | Bắt buộc | Chưa thực thi | Điền actual; response/ảnh/query/audit; commit/dataset/ngày test |
| UAT-TEL-02 | FR-TEL-02 | Có Fleet snapshot, telemetry có thể thiếu | Chọn data_status → xem vehicle ID,VIN,plate,ODO,SOH,nhiệt,silent_hours và trang kế | Không rò dữ liệu chuyển tenant; null không tự thành 0; trạng thái được giữ | Bắt buộc | Chưa thực thi | Điền actual; response/ảnh/query/audit; commit/dataset/ngày test |
| UAT-TEL-03 | FR-TEL-03 | Có dữ liệu pin hoặc giá trị null | Xem count SOH<80,nhiệt>55 và data_as_of/rebuilding | Count đúng biên; phân biệt generated_at và data_as_of; không tự dựng SOH ngày cũ | Bắt buộc | Chưa thực thi | Điền actual; response/ảnh/query/audit; commit/dataset/ngày test |
| UAT-TEL-04 | FR-TEL-04 | Môi trường kiểm thử riêng; fixture 28/09 và correction | Build revision ban đầu → nạp correction qua công cụ có sẵn → rebuild → đọc lại | Fixture 28/09 chuyển PARTIAL/4 chuyến sang OK/36km/5 chuyến theo mẫu; API daily đối chiếu theo contract riêng | Bắt buộc | Chưa thực thi | Điền actual; response/ảnh/query/audit; commit/dataset/ngày test |
| UAT-IDP-01 | FR-IDP-01 | Có user và token cá nhân cấu hình server | Gửi bearer → server map user_account_id → resolve grants → gọi báo cáo | Caller không thể tự chọn actor/grants bằng query/body; không ghi token vào tài liệu/log | Bắt buộc | Chưa thực thi | Điền actual; response/ảnh/query/audit; commit/dataset/ngày test |
| UAT-IDP-02 | FR-IDP-02 | Có bốn role mẫu và user/tenant tham chiếu hợp lệ | Dùng script/fixture có kiểm soát để gán role,scope_mode và thời hạn; đọc lại kết quả | Role/grant không vượt scope được giao; SELF_ONLY và SELF_AND_CHILDREN có demo riêng | Bắt buộc | Chưa thực thi | Điền actual; response/ảnh/query/audit; commit/dataset/ngày test |
| UAT-IDP-03 | FR-IDP-03 | User có role và scope đọc; grant ghi được cấp riêng | Cấp ALLOW write theo scope → thử PATCH → thu hồi hoặc thêm DENY → thử lại | Viewer không ghi; Operator có grant ghi được; revoke/DENY chặn request tiếp theo; lưu bằng chứng thay đổi | Bắt buộc | Chưa thực thi | Điền actual; response/ảnh/query/audit; commit/dataset/ngày test |
| UAT-IDP-04 | FR-IDP-04 | Bộ user synthetic, scope cha/con và hai nhánh | Gọi năm nhóm báo cáo và CSV/PATCH bằng các account mẫu | 403 ngoài scope; không dùng ẩn nút làm bảo mật; GLOBAL vẫn chọn scope; lưu ma trận actual | Bắt buộc | Chưa thực thi | Điền actual; response/ảnh/query/audit; commit/dataset/ngày test |
| UAT-AUTH-01 | FR-IDP-01 | Có URL API, không token hoặc token lạ | Gọi một read và một PATCH | 401, không dữ liệu, không log secret | Bắt buộc | Chưa thực thi | Điền actual; response/ảnh/query/audit; commit/dataset/ngày test |
| UAT-SCOPE-01 | FR-IDP-04; FR-FLT-01; FR-TEL-02 | Cây có xe node cha, con và nhánh B | User SELF_ONLY gọi cha; operator nhánh A gọi B | SELF_ONLY không thấy xe con; nhánh B ngoài quyền trả 403 | Bắt buộc | Chưa thực thi | Điền actual; response/ảnh/query/audit; commit/dataset/ngày test |
| UAT-ORGROOT-01 | FR-ORG-01 | User chỉ có quyền nhánh con của org | GET org-overview ở scope nhánh | Không trả tổng toàn organization; kết quả theo filter hiện có có thể rỗng | Bắt buộc | Chưa thực thi | Điền actual; response/ảnh/query/audit; commit/dataset/ngày test |
| UAT-DENY-01 | FR-IDP-03; FR-ACT-02 | Có read scope và ALLOW write; thêm DENY cùng country/scope | PATCH case; sau đó GET cùng case theo quyền | PATCH 403, quyền đọc vẫn có; case không bị sửa | Bắt buộc | Chưa thực thi | Điền actual; response/ảnh/query/audit; commit/dataset/ngày test |
| UAT-RATE-01 | FR-TEL-01; FR-FLT-01 | Fixture total=0 và row telemetry MISSING | Gọi daily và Fleet, so rate/null | Total=0 rate null; MISSING row có thể thuộc reporting theo API; không assert theo sample rate | Bắt buộc | Chưa thực thi | Điền actual; response/ảnh/query/audit; commit/dataset/ngày test |
| UAT-BOUNDARY-01 | FR-TEL-03 | SOH 80,0/79,9; nhiệt 55/55,1 | Tính daily trên fixture | Chỉ 79,9 thuộc SOH alert; chỉ 55,1 thuộc temp alert | Bắt buộc | Chưa thực thi | Điền actual; response/ảnh/query/audit; commit/dataset/ngày test |
| UAT-LATEST-01 | FR-TEL-02 | Latest telemetry ngoài scope, bản cũ trong scope | GET list/daily | Không fallback metric/revision/job ID của revision cũ | Bắt buộc | Chưa thực thi | Điền actual; response/ảnh/query/audit; commit/dataset/ngày test |
| UAT-LOG-01 | FR-ERR-01; FR-ERR-02 | Fixture TIMEOUT HTTP 0 và route chỉ success | Đọc hourly/top-errors | TIMEOUT vẫn là lỗi; success-only không có nhóm lỗi; p95 từ raw | Bắt buộc | Chưa thực thi | Điền actual; response/ảnh/query/audit; commit/dataset/ngày test |
| UAT-CASE-01 | FR-ACT-02; FR-ACT-03 | Case đã đóng hoặc key đã dùng | PATCH closed→IN_PROGRESS; reuse UUID với body khác | 409; không thêm tác động do lệnh bị từ chối | Bắt buộc | Chưa thực thi | Điền actual; response/ảnh/query/audit; commit/dataset/ngày test |
| UAT-PAGE-01 | FR-ACT-01; FR-TEL-02 | Có cursor trang đầu | Đổi filter hoặc correction làm source version đổi rồi dùng cursor cũ | 422, tải lại trang đầu; không trả dữ liệu lẫn filter | Bắt buộc | Chưa thực thi | Điền actual; response/ảnh/query/audit; commit/dataset/ngày test |
| UAT-ID-01 | FR-FLT-02 | Xe có ID 18 chữ số và biển số null | API→client/Excel→đối chiếu lại ID | Không làm tròn ID; plate null không chặn xem xe | Bắt buộc | Chưa thực thi | Điền actual; response/ảnh/query/audit; commit/dataset/ngày test |
| UAT-REVOKE-01 | FR-IDP-02; FR-IDP-03 | Operator có role và direct grant write | Chuyển sang VIEWER bằng quy trình demo; revoke write, gọi PATCH mới | 403; có nhật ký before/after; không giả role name tự thu hồi direct grant | Bắt buộc | Chưa thực thi | Điền actual; response/ảnh/query/audit; commit/dataset/ngày test |

## 3. Ma trận truy vết

| Requirement | Nhóm | UAT |
| --- | --- | --- |
| FR-FLT-01 | Fleet Overview | UAT-FLT-01, UAT-SCOPE-01, UAT-RATE-01 |
| FR-FLT-02 | Fleet Overview | UAT-FLT-02, UAT-ID-01 |
| FR-FLT-03 | Fleet Overview | UAT-FLT-03 |
| FR-ORG-01 | Organization/User | UAT-ORG-01, UAT-ORGROOT-01 |
| FR-ORG-02 | Organization/User | UAT-ORG-02 |
| FR-ORG-03 | Organization/User | UAT-ORG-03 |
| FR-ERR-01 | Error Report | UAT-ERR-01, UAT-LOG-01 |
| FR-ERR-02 | Error Report | UAT-ERR-02, UAT-LOG-01 |
| FR-ERR-03 | Error Report | UAT-ERR-03 |
| FR-ACT-01 | Action List | UAT-ACT-01, UAT-PAGE-01 |
| FR-ACT-02 | Action List | UAT-ACT-02, UAT-DENY-01, UAT-CASE-01 |
| FR-ACT-03 | Action List | UAT-ACT-03, UAT-CASE-01 |
| FR-ACT-04 | Action List | UAT-ACT-04 |
| FR-TEL-01 | Telemetry | UAT-TEL-01, UAT-RATE-01 |
| FR-TEL-02 | Telemetry | UAT-TEL-02, UAT-SCOPE-01, UAT-LATEST-01, UAT-PAGE-01 |
| FR-TEL-03 | Telemetry | UAT-TEL-03, UAT-BOUNDARY-01 |
| FR-TEL-04 | Telemetry | UAT-TEL-04 |
| FR-IDP-01 | IDP | UAT-IDP-01, UAT-AUTH-01 |
| FR-IDP-02 | IDP | UAT-IDP-02, UAT-REVOKE-01 |
| FR-IDP-03 | IDP | UAT-IDP-03, UAT-DENY-01, UAT-REVOKE-01 |
| FR-IDP-04 | IDP | UAT-IDP-04, UAT-SCOPE-01 |

## 4. Gợi ý dùng test có sẵn

Chọn ScopeAccessTest/ScopeGrantIntegrationTest cho phạm vi; ActionListWriteIntegrationTest cho write/idempotency; TelemetryReportHttpIntegrationTest cho daily/latest; RequestReportHttpIntegrationTest cho lỗi request; FleetTelemetryReconciliationTest cho mẫu số; test snapshot/org/user tương ứng. Việc tài liệu liệt kê test không có nghĩa chúng đã chạy đạt. Chỉ chạy môi trường PostgreSQL/Redis kiểm thử riêng theo README, không reset UAT thật.

Phụ lục raw telemetry, toàn bộ schema J1/J2, export Parquet, stress test đa replica và backup/disaster drill của bản 1.0 không là deliverable bắt buộc 1.1. Những tính năng đã tồn tại không bị xóa khỏi project.

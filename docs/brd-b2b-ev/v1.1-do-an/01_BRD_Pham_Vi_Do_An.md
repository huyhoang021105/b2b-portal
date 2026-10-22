# BRD tổng thể — MVP báo cáo và giám sát xe điện

Phiên bản 1.1 · Ngày 22/10/2026 · Phạm vi đồ án sinh viên · Dự thảo

## 1. Mục tiêu và thay đổi so với 1.0

Đồ án xây dựng một hệ thống báo cáo, giám sát đội xe điện và xử lý lỗi cơ bản trên nền backend sẵn có. Mục tiêu là có phạm vi hoàn thành rõ ràng, dữ liệu demo có thể đối soát và quyền truy cập theo tổ chức. Phiên bản 1.1 thay thế phạm vi triển khai 1.0; bản cũ giữ làm tham khảo mở rộng.

Giới hạn còn sáu nhóm: Fleet Overview, Organization/User, Error Report, Action List, Telemetry và IDP. Đồ án không phải hệ thống tác nghiệp toàn vòng đời xe. Người dùng xem dữ liệu đã nạp; chỉ Action List có thao tác cập nhật nghiệp vụ trong MVP. IDP thực hiện cấu hình danh tính/role/quyền tối thiểu bằng seed/script và API được bảo vệ.

Tên IDP (Identity Provider) trong tài liệu là nhóm nhận diện người dùng và cấu hình quyền cho đồ án. Không xây một nhà cung cấp danh tính mới. Project có keycloak_sub/keycloak_realm trong schema nhưng chưa đủ chứng minh tích hợp đăng nhập Keycloak đang hoạt động; MVP tái dùng bearer token map ở server.

## 2. Phạm vi hoàn thành

| Phân hệ | Bắt buộc trong đồ án | Giới hạn để dễ hoàn thành |
| --- | --- | --- |
| Fleet Overview | KPI xe, trạng thái, phân công hiện tại, biến động 1/7 ngày, danh sách xe | Chỉ đọc snapshot; không tạo/sửa xe hoặc giao xe |
| Organization/User | Tổng quan tổ chức, danh sách user, role và trạng thái đăng nhập/membership | Chỉ đọc báo cáo; không xây CRUD tổ chức/tài khoản |
| Error Report | Lỗi request theo giờ, error rate, p95 và Top Errors | Dùng fixture log; không làm collector production |
| Action List | Danh sách/lọc/sort/paging, cập nhật status/assignee/note có quyền, CSV | Ca lỗi hệ thống; không issue sửa chữa xe/WO |
| Telemetry | Daily, danh sách xe, thiếu dữ liệu, SOH/nhiệt, một demo correction | Không thiết bị thực, GPS map, phiên sạc, trend SOH thiếu nguồn |
| IDP | Token nhận diện; 4 role cố định; scope; ALLOW/DENY cho case write; cấp/thu hồi demo | Seed/script có kiểm soát; không SSO/MFA/password reset hoặc role designer |

## 3. Đối tượng và đầu ra

Sinh viên vừa làm BA, phát triển và kiểm thử. Giảng viên/người hướng dẫn duyệt phạm vi và nhận bằng chứng demo. Tác nhân hệ thống gồm Admin demo, Manager, Operator và Viewer. Dữ liệu identity thiếu được bổ sung bằng fixture synthetic, không gọi đó là dữ liệu người dùng thật.

Đầu ra bắt buộc: backend chạy được, PostgreSQL có dữ liệu đã nạp, bộ cấu hình tài khoản/quyền demo, báo cáo có thể xem bằng Grafana và/hoặc API client, Action List PATCH/CSV qua API, tài liệu trường dữ liệu và bộ UAT có expected/actual. Giữ Grafana hiện có; không bắt buộc xây frontend riêng. Nếu có giao diện, dùng cùng API và quyền; không tạo hai bộ tính KPI.

## 4. Tiêu chí hoàn thành

Sáu nhóm chức năng đều có dữ liệu và kịch bản demo; yêu cầu bắt buộc trong tài liệu 02 có UAT đạt hoặc ngoại lệ được giảng viên chấp nhận. Kiểm tra tổng Fleet/Telemetry, tách null và 0, quyền hai nhánh/SELF_ONLY, cập nhật case đúng quyền, retry và correction. Nộp được hướng dẫn chạy/reset fixture trong DB riêng, ảnh hoặc response và bảng kết quả UAT.

Không đặt mục tiêu doanh nghiệp như SLA 99,5%, xử lý hàng triệu xe, RPO/RTO hoặc tiết kiệm chi phí. Chỉ đo thời gian đáp ứng trên máy demo và ghi cấu hình thật. Bộ dữ liệu 168 xe là phạm vi chứng minh đồ án, không là cam kết năng lực sản phẩm.

## 5. Nguyên tắc và nhãn bằng chứng

HT=có mã/contract hiện tại, không mặc định đã chạy đạt; DL=có dữ liệu/schema; ĐX=thiết kế cần bổ sung. IDP vai trò nghiệp vụ là ĐX dựa vào PDF; cơ chế token/scope/write grant là HT trong project. Bộ UAT là thiết kế, chưa được thực thi khi biên soạn BRD.

Mọi ngày nghiệp vụ dùng Asia/Ho_Chi_Minh. Filter scope không cấp quyền. Dữ liệu UAT được đọc từ file, không can thiệp hệ thống thật. CSV chỉ xuất Action List vì đã có chức năng. Các tiện ích cache/MV/backfill có thể tái dùng nhưng không trở thành hạng mục bắt buộc phải phát triển mới.

## 6. Hướng mở rộng sau đồ án

Sau khi MVP hoàn tất mới cân nhắc: frontend riêng; SSO/Keycloak và màn quản trị IDP; phân quyền xem từng module; collector log thật; trend pin có lịch sử; CRUD xe/driver/phân công; bảo trì/sạc/chi phí/kho/mobile. Đây chỉ là danh sách ý tưởng, không có requirement hay UAT bắt buộc trong 1.1. Khi bổ sung, tạo phiên bản BRD mới với nguồn dữ liệu và tiêu chí riêng.

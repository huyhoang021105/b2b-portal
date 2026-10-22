# Kế hoạch hoàn thành, nguồn tham khảo và mở rộng sau đồ án

Phiên bản 1.1 · Ngày 22/10/2026 · Phạm vi đồ án sinh viên · Dự thảo

## 1. Bốn mốc hoàn thành

| Mốc | Công việc | Sản phẩm để kiểm tra |
| --- | --- | --- |
| M1 Chạy được dữ liệu và quyền | Khởi động backend/DB; chọn dataset; chuẩn bị user/role/scope; thử GET 200/401/403 | Hướng dẫn chạy, danh mục fixture, ma trận quyền, nhật ký seed |
| M2 Hoàn thành báo cáo đọc | Fleet, Organization/User, Error Report, Telemetry; đối soát rate/null/total | Dashboard/API collection, query/response và ảnh đối soát |
| M3 Hoàn thành Action List và IDP demo | List/PATCH/CSV, lifecycle, retry, DENY/revoke; IDP bằng script | Bộ request theo role, audit case và log thay đổi grant |
| M4 Nghiệm thu và nộp | Chạy UAT, sửa lỗi trọng yếu, lưu bằng chứng, một correction, chuẩn bị bảo vệ | BRD 1.1, Excel UAT actual, hướng dẫn và kịch bản demo |

Không đặt lịch 4 tuần hay số ngày cố định khi chưa biết thời gian còn lại. Làm theo thứ tự mốc; phần mã đã có chỉ cần xác minh và tận dụng. Chỉ mở rộng khi M4 hoàn tất.

## 2. Việc cần bổ sung ít nhất

Chuẩn bị fixture identity/authz nhỏ nếu nguồn thiếu; một quy trình/script cấp/thu hồi role và direct grant có log; bộ request API-client theo role; chỉnh nhãn/đơn vị báo cáo khi panel cũ không khớp contract; bổ sung README và evidence UAT. Chỉ sửa backend khi kiểm tra cho thấy lỗi hoặc thiếu hành vi bắt buộc. Không viết lại engine report, IdP server, frontend riêng hoặc collector production.

## 3. Ba lựa chọn đã chốt cho phạm vi này

Q1: Dùng /telemetry/daily làm chuẩn KPI MVP; ground truth sample dùng theo định nghĩa riêng khi test generator/correction. Q2: IDP demo dùng token-map + role assignment + direct write grant; không xây SSO. Q3: Tận dụng Grafana/API client, giao diện mới là tùy chọn. Các lựa chọn này thu gọn workload và phải được trình bày khi duyệt đồ án.

Cần giảng viên xác nhận bộ dữ liệu và hình thức demo đủ yêu cầu môn học. Đây là bước rà soát phạm vi học thuật, không là điều kiện chặn việc chuẩn bị phần đã được yêu cầu.

## 4. Rủi ro nhỏ cần theo dõi

| Rủi ro | Cách xử lý trong đồ án |
| --- | --- |
| Thiếu identity/role/permission thực tế | Dùng synthetic fixture, ghi nguồn và giới hạn; không giả dữ liệu thật |
| Path/date giữa UAT và seed không khớp | Chọn dataset thống nhất, công bố mapping; demo riêng nếu chưa thể hợp nhất |
| Sample/API khác reporting và % | Chốt route daily; nhãn định nghĩa; test riêng từng contract |
| Role và direct write grant không tự đồng bộ | Quy trình cấp/thu hồi cả hai; UAT revoke sau đổi OPERATOR→VIEWER |
| Account active=false chưa được filter kiểm tra | Revoke grant hoặc bỏ token server; không demo khả năng chưa có |
| Dashboard đọc DB vượt quyền API | Dùng dashboard nội bộ với dữ liệu synthetic; chứng minh tenant isolation qua API. Không cung cấp dashboard chung cho nhiều khách hàng |
| Thiếu thời gian frontend/tích hợp thật | Dùng API client/Grafana và dữ liệu fixture, không bổ sung hạng mục ngoài MVP |

## 5. Nguồn tham khảo sử dụng

PDF /home/tts/Downloads/BRD_Tham_Khao_Fleetio_Tieng_Viet.pdf: BRD-17 và mục 5 ma trận quyền là cơ sở tổ chức phần IDP. PDF là phân tích tham khảo, không là đặc tả IDP thật; ADMIN/MANAGER/OPERATOR/VIEWER và giới hạn MVP là thiết kế đồ án.

Project: README.md; docs/data-dictionary-j1.md, docs/data-dictionary-j2.md; các contract w5-telemetry-query-contract, w5-action-list-query-contract, w5-request-report-query-contract; adapter/in responses và controllers; access ReportCallerFilter, ReportAccessService, PostgresScopeGrantReader, PermissionChecker, PostgresPermissionGrantReader; V1 schema identity/authz; V13/V15 seed; fixture/test các phân hệ. Không mặc định bảng có trong V1 đồng nghĩa chức năng đã triển khai.

Dữ liệu: /home/tts/Downloads/datauat và /home/tts/Downloads/telemetry_sample (2), đặc biệt README và ground_truth/edge_cases.json. Bản 1.0 giữ kiểm kê nguồn/profile chi tiết để tham khảo khi cần, không còn là baseline bắt buộc.

## 6. Hướng mở rộng — chỉ ghi nhận

Ưu tiên sau đồ án có thể là: frontend riêng, xác thực SSO/Keycloak thật, màn quản trị user/role, read permission từng module, request log collector, SOH history đủ nguồn. Sau đó mới cân nhắc tác nghiệp xe/driver/phân công, sạc, bảo trì, chi phí hoặc kho. Không thiết kế field/UAT cho các mục này trong 1.1; khi làm mới mở rộng BRD.

## 7. Thuật ngữ cần dùng

IDP: nhóm danh tính/quyền, hiện demo bằng token map. Role: nhóm vai trò, không tự thay direct permission trong code. Permission: hành động cho phép, MVP write case. Scope: phạm vi node/cây. Snapshot: ảnh theo ngày. Rollup: tổng theo scope. SOC/SOH: mức pin/sức khỏe pin. Error Report: thống kê request lỗi. Action List: các ca lỗi cần xử lý. Revision: phiên bản dữ liệu, khác giờ tải response. UAT: nghiệm thu bằng dữ liệu và kết quả thực tế.

Phiên bản 1.1 là dự thảo để sinh viên/giảng viên thống nhất; không gắn Approved hay UAT Passed khi chưa có bằng chứng.

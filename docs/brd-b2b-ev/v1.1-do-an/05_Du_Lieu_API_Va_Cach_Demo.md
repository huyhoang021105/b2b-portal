# Dữ liệu, API, báo cáo và cách trình diễn

Phiên bản 1.1 · Ngày 22/10/2026 · Phạm vi đồ án sinh viên · Dự thảo

## 1. Nguồn dữ liệu đủ cho đồ án

| Nguồn | Sử dụng trong MVP | Giới hạn |
| --- | --- | --- |
| datauat/biz_vehicle, biz_driver, biz_asset_assignment JSON | Tham chiếu xe/tài xế/phân công; 168 xe, 304 tài xế, 214 assignment tại lần khảo sát | Không phải đủ identity/authz và không đủ lịch sử mọi thuộc tính |
| telemetry_sample (2) | ODO, trip, latest battery, device map và edge cases; 30 ngày 03/09–02/10/2026 | Tự sinh; 4.276 ODO và 4.710 trip; latest pin không dựng đủ lịch sử SOH |
| Seed V13/V15 và fixture identity/authz của project | Cây tổ chức, user và quyền để demo Organization/User/IDP | Cần đối chiếu path; có thể dùng user synthetic, không gọi là dữ liệu người dùng thật |
| Fixture requestreport/scoped-requests.sql và bench seed | Dữ liệu Error Report | Chưa có collector request log production trong project |
| Fixture actionlist/scoped-cases.sql và occurrence test | Ca lỗi có status/severity/assignee để demo | Tránh nhầm case phần mềm với lỗi kỹ thuật xe |

Chọn một bộ dữ liệu nhất quán trước buổi demo. Có thể dùng dataset project seed cho toàn bộ năm báo cáo và bộ telemetry_sample riêng để minh họa correction; nếu hai bộ khác cây/path/ngày phải ghi rõ, không ghép số liệu để khẳng định đối soát chéo. Mọi fixture chỉ nạp trên DB demo riêng, có hướng dẫn reset và dữ liệu tham chiếu.

## 2. API sử dụng lại

| Nhóm | Route/cơ chế | Input chính | Output/giới hạn |
| --- | --- | --- | --- |
| Fleet Overview | GET /reports/fleet-overview | date,scope_path | KPI Fleet và metadata |
| Fleet Overview | GET /reports/vehicles | date,scope_path,status/cursor/limit theo route | Xe snapshot; limit mặc định 50, tối đa 200 |
| Organization/User | GET /reports/org-overview | date,scope_path | Tổng org, chỉ caller phủ root |
| Organization/User | GET /reports/users | date,scope_path,role,never_logged_in,cursor,limit | Danh sách user không lộ full email/tên |
| Error Report | GET /reports/requests/hourly | scope_path,from,to,component,route | Tối đa 31 ngày/1000 dòng; p95 raw ms |
| Error Report | GET /requests/top-errors | Như hourly; limit 1..100 | Top nhóm lỗi; rate 0–100 |
| Action List | GET /action-list | scope_path,status,severity,component,assignee,sort,page_size,cursor | Mặc định ca mở; page tối đa 200 |
| Action List | PATCH /action-list/{id} | scope_path,Idempotency-Key,status,assignee_user_id,resolution_note | Quyền ghi riêng; response object case |
| Action List | GET /action-list/export.csv | scope_path và filters như list | CSV theo quyền; giới hạn cap; manifest |
| Telemetry | GET /telemetry/daily | date,scope_path | Daily object; reporting_rate 0–1 |
| Telemetry | GET /telemetry/vehicles | date,scope_path,data_status,page_size,cursor,sort=VEHICLE_ID | Một row Fleet vehicle; latest telemetry hợp quyền |
| IDP demo | Bearer filter + seed/script quản trị | Token server-map; role/scope/grant | Không có API login/role CRUD mới trong phạm vi |


Các route report trả data/meta theo contract; PATCH trả object case; CSV là attachment. 401 thiếu/sai token; 403 scope/quyền không hợp lệ; 409 chuyển trạng thái/idempotency conflict; 422 validation/cursor; 503 timeout/DB không sẵn sàng. Legacy có route dùng 400, nhưng MVP ưu tiên các route trong bảng. Không tạo thêm API vì thay đổi tài liệu.

## 3. Cách trình bày với ít công sức

SCR-01 Fleet: tận dụng dashboard Fleet hiện có; nếu thiếu danh sách/filter thì demo qua API client. Hiển thị date/scope, tổng/status, assigned/unassigned, active_rate, biến động và watermark.

SCR-02 Organization/User: dùng API client hoặc một bảng báo cáo; org counts và user list với role/never_logged_in. Không cần form tạo organization/user.

SCR-03 Error Report: bảng hourly và Top Errors bằng dashboard/API; dùng filter thời gian/component/route, số request, số lỗi, error rate và p95. Nêu “Dữ liệu minh họa” khi dùng fixture.

SCR-04 Action List: dashboard/API để tra cứu; API client để PATCH và CSV. Không bắt buộc làm nút sửa trong Grafana. Bản demo gồm viewer bị chặn và operator được cập nhật cùng một case.

SCR-05 Telemetry: dashboard có sẵn hoặc API daily/list; hiển thị reporting/missing/silent/SOH/nhiệt và metadata. Dùng một case đến muộn để giải thích revision. Không làm bản đồ hoặc lịch sử SOH giả.

IDP không có màn hình bắt buộc; nộp ma trận role/scope/grant và script/fixture, cộng response trước/sau thu hồi. Các panel cũ dùng legacy contract không tự được coi là khớp daily: khi chưa sửa SQL/panel, nhãn phải ghi nguồn hoặc demo KPI chuẩn qua daily API.

Lọc ngày/scope phải dùng cùng giá trị khi đối soát Fleet/Telemetry. Timestamp hiển thị +07, date-only giữ nguyên. NULL hiển thị “Chưa có dữ liệu”; request lỗi hiển thị lỗi/trace ID, không giả count=0. Nếu dùng API client, các trạng thái này được minh họa bằng response và thuyết minh, không phát sinh yêu cầu frontend riêng.

## 4. Các công thức phải chốt để báo cáo đúng

| Chỉ số | Công thức/đơn vị dùng trong MVP |
| --- | --- |
| Fleet total | Tổng OPERATIONAL+MAINTENANCE+RETIRED = assigned+unassigned |
| Active rate | operational/total, 0–1; format % nhân 100 đúng một lần |
| Unassigned >7d | unassigned_days >7, không phải >=7 |
| Added/removed | Hiệu tập ID trong scope giữa D và D−1/D−7; thiếu mốc null |
| Telemetry reporting | Count latest row hợp quyền, kể cả row MISSING ở /telemetry/daily |
| Telemetry silent | Xe Fleet không có latest row được phép đọc |
| Telemetry missing | Không latest hợp quyền hoặc row MISSING; có thể khác silent |
| Telemetry reporting_rate | reporting/total, 0–1, null nếu total=0 |
| SOH/nhiệt | avg không null; cảnh báo SOH<80%, cell_temp>55°C, ngưỡng demo |
| Error rate | (CLIENT_ERROR+SERVER_ERROR+TIMEOUT)/mọi request ×100 |
| p95 | percentile_cont trên raw duration đúng nhóm, ms |

Ground truth sample định nghĩa vehicles_reporting chỉ gồm OK/PARTIAL và rate 0–100; khác daily API. MVP chọn daily API làm chuẩn báo cáo telemetry. Ground truth chỉ nghiệm thu quy tắc bộ mẫu tương ứng, không dùng trực tiếp để assert reporting_rate của daily. Nếu dashboard legacy còn reporting_rate_pct 0–100, phải đổi nhãn/chuyển đơn vị khi trình bày, không tự so hai số như cùng thang.

## 5. Yêu cầu phi chức năng vừa đủ

| Mã | Yêu cầu | Cách chứng minh |
| --- | --- | --- |
| NFR-01 | API xác thực, scope và write grant ở backend | Demo 401/403/SELF_ONLY/DENY; quyền không dựa vào ẩn UI |
| NFR-02 | Không lộ token/PII trong báo cáo và artifact | Credential qua env/API-client secret, user report giữ email_domain; kiểm tra file nộp |
| NFR-03 | Kết quả đúng và không ghi dở | Đối soát counts, null/rate; retry case; một correction; dùng transaction có sẵn |
| NFR-04 | Truy vết được xử lý lỗi | Case audit/idempotency; metadata/run ID của báo cáo; nhật ký thay đổi cấu hình IDP |
| NFR-05 | Có thể chạy lại trên môi trường đồ án | README prerequisites, nạp/reset DB riêng, start backend/Grafana và bộ request demo |
| NFR-06 | Ghi nhận hiệu năng thật | Chạy một bộ request trên 168 xe hoặc dataset demo đã chốt, ghi máy/số dòng/thời gian; timeout API theo cấu hình hiện có |

Không đưa availability production, tải lớn, HA, auto-scaling, MFA, vận hành nhiều quốc gia, thảm họa hoặc benchmark cache/MV thành điều kiện qua môn. Những phần đã có có thể dùng nhưng không phát triển thêm chỉ để đủ tài liệu.

## 6. Kịch bản bảo vệ 15–20 phút đề xuất

1) Giới thiệu phạm vi và dữ liệu; 2) Manager xem Fleet và Organization/User; 3) Error Report chỉ ra nhóm request lỗi; 4) Viewer xem case nhưng PATCH bị 403, Operator nhận/xử lý/retry và xuất CSV; 5) Telemetry tổng hợp/xe thiếu dữ liệu/biên SOH; 6) Thu hồi write grant và request mới bị chặn; 7) Nếu đủ thời gian chạy correction hoặc trình bày artifact lần chạy đã lưu. Thứ tự và thời lượng là gợi ý, không cam kết lịch thực hiện.

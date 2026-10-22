# Hồ sơ nguồn, trường dữ liệu và khoảng trống thông tin

Phiên bản 1.2 · Ngày 22/10/2026 · Giai đoạn: thu thập thông tin và phân tích sơ bộ · Chưa phê duyệt nghiệp vụ

## 1. Danh mục nguồn và giới hạn sử dụng

| ID | Nguồn | Vị trí | Thông tin có thể khai thác | Giới hạn bằng chứng |
| --- | --- | --- | --- | --- |
| SRC-01 | Người dùng mô tả bối cảnh dự án | Trao đổi hiện tại | BA đang thu thập dữ liệu cho dự án mới; biết trường dữ liệu và IDP/phân quyền; 6 chủ đề quan tâm | Xác nhận bối cảnh từ người yêu cầu; chưa có phỏng vấn các bên nghiệp vụ |
| SRC-02 | datauat | /home/tts/Downloads/datauat | Xe, tài xế, phân công: cấu trúc và giá trị quan sát | Ảnh dữ liệu; không đủ kết luận quy trình, trường bắt buộc hoặc chủ dữ liệu |
| SRC-03 | telemetry_sample (2) | /home/tts/Downloads/telemetry_sample (2) | ODO, trip, pin latest, mapping thiết bị, raw và ground truth | Dữ liệu tự sinh; quy tắc generator không phải quyết định nghiệp vụ |
| SRC-04 | Schema project | src/main/resources/db/migration/V1__source_schemas.sql | Thực thể/cột identity, authz và dữ liệu liên quan | DDL tham khảo; chưa xác nhận schema hệ thống nguồn hiện hành |
| SRC-05 | Mã và contract project | src/main/java/com/company/report/access; docs/w5-*-query-contract.md | Cơ chế scope/permission và ví dụ báo cáo | Tham chiếu kỹ thuật; không mặc định là AS-IS khách hàng hoặc TO-BE dự án mới |
| SRC-06 | PDF Fleetio tiếng Việt | /home/tts/Downloads/BRD_Tham_Khao_Fleetio_Tieng_Viet.pdf | BRD-17 và mục 5: User/Role/Permission và ma trận tham khảo | Nguồn gợi ý khai thác yêu cầu, không là danh mục role/quyền chính thức |
| SRC-07 | Bộ BRD 1.0/1.1 đã lập | docs/brd-b2b-ev; v1.1-do-an | Lịch sử biên soạn và gợi ý đã tạo | Không dùng các vai trò đề xuất/định nghĩa MVP/UAT cũ làm dữ kiện đã xác nhận |


## 2. Ý nghĩa của “toàn bộ trường dữ liệu” ở giai đoạn này

Danh mục kèm theo kiểm kê toàn bộ field xuất hiện trong các file JSON được chỉ định và payload raw telemetry, có cả field lồng trong danh sách GPS. Các bảng identity/authz trọng tâm được kiểm kê theo DDL V1 trong project; các field API đã đối chiếu ở bản trước chỉ nằm ở sheet tham khảo kỹ thuật. Tính đầy đủ chỉ nằm trong các nguồn này, không khẳng định đã có toàn bộ dữ liệu doanh nghiệp, schema đang chạy hoặc catalog IDP production.

Danh mục trường là tài sản khảo sát, không là danh sách cột cần tạo hoặc field bắt buộc có trên giao diện. Việc cùng một tên field xuất hiện ở nguồn và API không đủ kết luận đó là cùng một định nghĩa nghiệp vụ. Không nhập 206 field thiết kế bảo trì/sạc/kho/chi phí ở bản 1.0 vào hồ sơ hiện hành.

## 3. Cách đọc từ điển và bổ sung thông tin

| Thuộc tính cần quản lý | Cách điền trong đợt này |
| --- | --- |
| Tên trường vật lý / thực thể | Giữ nguyên theo file hoặc DDL, có nguồn để tra |
| Kiểu quan sát / kiểu khai báo | Tách JSON suy từ mẫu và kiểu SQL khai báo; không trộn |
| Định nghĩa nghiệp vụ | Định nghĩa gợi ý từ tên/code chỉ là TK; chủ dữ liệu cần xác nhận |
| Giá trị NULL / enum | Ghi điều quan sát; 0% NULL không suy ra bắt buộc, enum mẫu không suy ra danh mục đầy đủ |
| Bắt buộc / điều kiện sử dụng | DDL có thể khai báo NOT NULL; quy tắc nghiệp vụ vẫn cần phỏng vấn |
| Đơn vị / hệ số / thời gian | Ghi theo generator/schema nếu có; xác nhận protocol thực tế trước dùng |
| Nguồn gốc và chủ dữ liệu | Nguồn file có thể xác định; data owner và source of truth còn để mở |
| Quyền xem / sửa / xuất | Cần ma trận IDP theo đối tượng và mục đích; không suy từ việc field tồn tại |
| Phân loại dữ liệu | Sàng lọc sơ bộ thông tin cá nhân/vị trí/định danh; chính sách cần chủ dữ liệu duyệt |
| Mục đích nghiệp vụ / người dùng | Chưa đủ thông tin: điền sau phỏng vấn, không tự suy từ tên dashboard |
| Trạng thái xác minh | QS/TK/chờ xác nhận, có người và ngày khi nhận xác nhận thực tế |

Excel có cột owner, định nghĩa được xác nhận và tham chiếu biên bản để BA điền dần. Các ô trống là có chủ ý. Không đưa token, email đầy đủ, ciphertext hoặc danh sách thông tin cá nhân thực vào ví dụ tài liệu.

## 4. Quan hệ có thể khảo sát từ dữ liệu

Xe có ID/VIN, trạng thái, tổ chức và tenant. Tài xế có thể tồn tại không có user_account; cần xác nhận mối quan hệ giữa driver và user. Phân công có vehicle_id/driver_id/role và khoảng hiệu lực; dữ liệu không tự chứng minh giới hạn số tài xế/xe cùng lúc. Telemetry có vehicle_id, mapping thiết bị, thời gian đo, chất lượng và một số dữ liệu pin. IDP có tài khoản, membership, role assignment và direct permission grant theo schema tham khảo.

Đây là mô hình liên hệ sơ bộ để kiểm tra khóa và hỏi data owner; chưa phải ERD mục tiêu đã thiết kế. Nếu mapping thiết bị hiện chỉ có ảnh hiện tại, chưa đủ suy ra xe sở hữu bản tin cũ sau tháo/lắp pin hoặc đổi thiết bị.

## 5. Các khoảng trống dữ liệu quan trọng

GAP-01 Thiếu catalog role/permission và policy chính thức của IDP hiện hành. GAP-02 Thiếu nguồn identity/authz thực tế kèm data owner và thời gian hiệu lực. GAP-03 Chưa có AS-IS người dùng và cách ra quyết định. GAP-04 Thiếu định nghĩa nghiệp vụ chuẩn cho hoạt động xe, reporting, missing và lỗi. GAP-05 Latest pin không đủ lịch sử SOH; sample là dữ liệu tự sinh. GAP-06 Chưa có hợp đồng scale/timezone/protocol thiết bị thực. GAP-07 Chưa biết retention, quyền chia sẻ, masking và phạm vi xuất dữ liệu. GAP-08 Chưa xác minh source of truth giữa owner/holder/manager và các path. GAP-09 Chưa rõ Error Report/Action List có cùng phục vụ nhóm vận hành hay khác nghiệp vụ. GAP-10 Chưa có quy mô, ưu tiên, giá trị kinh doanh và người phê duyệt.

## 6. Những điều có thể kiểm tra ngay bằng hồ sơ

Kiểm kê field/kiểu/NULL; đối chiếu khóa và tham chiếu; xác định trường toàn NULL hoặc có giá trị lạ; so tên field giữa nguồn; liệt kê khác biệt định nghĩa và đơn vị; ghi câu hỏi cần owner trả lời. Chỉ ghi kết quả thực sự tính được. Kiểm tra tính hợp lệ kỹ thuật không thay thế xác nhận nghiệp vụ.

Ví dụ cần chú ý: ID số lớn có nguy cơ mất chính xác khi chuyển qua spreadsheet/client; VIN legacy có thể ngắn hơn 17 ký tự; plate có thể NULL; driver không tài khoản không mặc định là lỗi. Việc chấp nhận hoặc xử lý từng loại cần quy tắc và owner quyết định, không tự sửa nguồn để khớp suy đoán.

## 7. Kết quả kiểm kê của lần biên soạn

| Phạm vi | Số mục | Ý nghĩa |
| --- | --- | --- |
| Field JSON mảng | 179 | Mọi key quan sát trong JSON nguồn, kể cả ground truth |
| Field metadata JSON object | 30 | Field path trong edge_cases.json, không phải giao dịch xe |
| Field raw theo message/path | 108 | Có envelope và field trong points[]; không đếm mỗi điểm là một field |
| Cột identity/authz DDL | 110 | Đủ cột khai báo của tám bảng đã chọn, không phải toàn hệ thống IDP |
| Field API tham khảo | 129 | Ngữ cảnh contract; không chọn làm yêu cầu dự án mới |

| File | Số dòng | Số field | Giới hạn |
| --- | --- | --- | --- |
| datauat/b2b_portal_biz_asset_assignment.json | 214 | 15 | QS từ file; không là quy mô production |
| datauat/b2b_portal_biz_driver.json | 304 | 32 | QS từ file; không là quy mô production |
| datauat/b2b_portal_biz_vehicle.json | 168 | 45 | QS từ file; không là quy mô production |
| telemetry_sample (2)/b2b_portal_biz_odometer_daily.json | 4276 | 18 | QS từ file; không là quy mô production |
| telemetry_sample (2)/b2b_portal_biz_trip.json | 4710 | 20 | QS từ file; không là quy mô production |
| telemetry_sample (2)/b2b_portal_biz_vehicle_battery_telemetry.json | 163 | 17 | QS từ file; không là quy mô production |
| telemetry_sample (2)/b2b_portal_telemetry_device_map.json | 168 | 4 | QS từ file; không là quy mô production |
| telemetry_sample (2)/ground_truth/telemetry_daily_rollup_expected.json | 622 | 11 | QS từ file; không là quy mô production |
| telemetry_sample (2)/ground_truth/telemetry_daily_snapshot_expected.json | 4276 | 17 | QS từ file; không là quy mô production |

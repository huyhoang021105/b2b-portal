# Từ điển dữ liệu nguồn và mô hình trường bổ sung

Phiên bản: 1.0 · Ngày: 22/10/2026 · Trạng thái: Dự thảo đầy đủ để thẩm định nghiệp vụ

## 1. Hướng dẫn đọc và quy ước

Phụ lục A liệt kê mọi field xuất hiện trong các mảng JSON đã cung cấp, bao gồm toàn bộ ground truth. Kiểu là kiểu quan sát trong JSON, KHÔNG phải DDL. Số NULL là kết quả khảo sát, KHÔNG chứng minh trường tùy chọn hoặc bắt buộc. Field toàn NULL cần đối chiếu schema/contract. Không đưa dữ liệu cá nhân, ciphertext hoặc danh sách định danh thật vào ví dụ.

Phụ lục B là mô hình trường bổ sung cho sản phẩm, Y=bắt buộc, N=có điều kiện/tùy chọn theo mô tả. Các aggregate mới kế thừa common_record; bảng line/journal phải liên kết parent và kế thừa scope của parent, không tin scope client. Decimal quy định ở đây là thiết kế logical; cần kiểm tra độ lớn tiền/km thực tế trước DDL.

ID lớn giữ dưới dạng text khi nhập Excel và khi client JS có nguy cơ mất chính xác; API hiện có vẫn có thể trả JSON number. Chuyển API sang chuỗi phải version/migration contract, không mô tả là hiện trạng. Timestamp có offset được chuẩn hóa UTC; ngày nghiệp vụ là DATE UTC+7.

## 2. Quan hệ dữ liệu

```mermaid
erDiagram
 ORGANIZATION ||--o{ TENANT : contains
 TENANT ||--o{ VEHICLE : owns
 VEHICLE ||--o{ ASSET_ASSIGNMENT : assigned
 DRIVER ||--o{ ASSET_ASSIGNMENT : receives
 VEHICLE ||--o{ DEVICE_ASSIGNMENT : maps
 VEHICLE ||--o{ BATTERY_INSTALLATION : installs
 BATTERY_ASSET ||--o{ BATTERY_INSTALLATION : moves
 VEHICLE ||--o{ TRIP : runs
 VEHICLE ||--o{ ODOMETER_DAILY : measures
 VEHICLE ||--o{ TELEMETRY_SNAPSHOT : reports
 VEHICLE ||--o{ INSPECTION_SUBMISSION : checked
 VEHICLE ||--o{ VEHICLE_ISSUE : has
 VEHICLE ||--o{ WORK_ORDER : repaired
 WORK_ORDER ||--o{ WORK_ORDER_LINE : includes
 VEHICLE ||--o{ CHARGING_SESSION : charges
 VEHICLE ||--o{ EXPENSE_ENTRY : incurs
```

Các quan hệ mô tả nghiệp vụ; không đồng nghĩa toàn bộ bảng đã tồn tại. Vehicle/driver history không xóa theo master. user_account liên kết tùy chọn với driver. battery_serials là nhiều pin, cần installation lịch sử khi vận hành thay/đổi pin. Mapping thiết bị hiện tại trong sample chưa có valid_from/valid_to nên không đủ tự tái tạo lịch gắn.

## 3. A — Từ điển trường quan sát từ dữ liệu


### biz_asset_assignment

| Thực thể | Field | Ý nghĩa | Kiểu JSON quan sát | Bắt buộc schema | NULL quan sát | Enum quan sát | Kiểm tra/đơn vị | Phân loại | Nguồn |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| biz_asset_assignment | active | Cờ hiệu lực ở nguồn, không thay thế kiểm tra khoảng thời gian | bool | Chưa chốt schema từ sample | 0/214 (0.0%) | — | Kiểm tra theo thực thể; không suy NOT NULL/enum DB chỉ từ mẫu | Nội bộ theo scope | datauat/b2b_portal_biz_asset_assignment.json |
| biz_asset_assignment | country_code | Mã quốc gia của dữ liệu | str | Chưa chốt schema từ sample | 0/214 (0.0%) | id, vn | Kiểm tra theo thực thể; không suy NOT NULL/enum DB chỉ từ mẫu | Nội bộ theo scope | datauat/b2b_portal_biz_asset_assignment.json |
| biz_asset_assignment | created_at | Thời điểm tạo tại nguồn | str | Chưa chốt schema từ sample | 0/214 (0.0%) | — | Timestamp có timezone; lưu Instant; hiển thị +07 | Nội bộ theo scope | datauat/b2b_portal_biz_asset_assignment.json |
| biz_asset_assignment | driver_id | ID tài xế, đối chiếu biz.driver.id | int | Chưa chốt schema từ sample | 0/214 (0.0%) | — | Giữ chính xác định danh; FK logic phải đối chiếu nguồn | Nội bộ theo scope | datauat/b2b_portal_biz_asset_assignment.json |
| biz_asset_assignment | effective_from | Bắt đầu hiệu lực; so sánh Instant đã chuẩn hóa | str | Chưa chốt schema từ sample | 0/214 (0.0%) | — | Timestamp có timezone; lưu Instant; hiển thị +07 | Nội bộ theo scope | datauat/b2b_portal_biz_asset_assignment.json |
| biz_asset_assignment | effective_until | Kết thúc hiệu lực; NULL thường là chưa kết thúc, cần hợp đồng nguồn | str | Chưa chốt schema từ sample | 74/214 (34.58%) | — | Timestamp có timezone; lưu Instant; hiển thị +07 | Nội bộ theo scope | datauat/b2b_portal_biz_asset_assignment.json |
| biz_asset_assignment | id | Khóa định danh bản ghi; giữ nguyên BIGINT, không ép qua floating point | int | Chưa chốt schema từ sample | 0/214 (0.0%) | — | Giữ chính xác định danh; FK logic phải đối chiếu nguồn | Nội bộ theo scope | datauat/b2b_portal_biz_asset_assignment.json |
| biz_asset_assignment | master | Phân công chính; phải kết hợp role và khoảng hiệu lực | bool | Chưa chốt schema từ sample | 0/214 (0.0%) | — | Kiểm tra theo thực thể; không suy NOT NULL/enum DB chỉ từ mẫu | Nội bộ theo scope | datauat/b2b_portal_biz_asset_assignment.json |
| biz_asset_assignment | oneprofile_joined_at | Thời điểm liên kết phân công ở OneProfile | str | Chưa chốt schema từ sample | 104/214 (48.6%) | — | Timestamp có timezone; lưu Instant; hiển thị +07 | Nội bộ theo scope | datauat/b2b_portal_biz_asset_assignment.json |
| biz_asset_assignment | organization_id | ID tổ chức pháp nhân; khác tenant_id | int | Chưa chốt schema từ sample | 0/214 (0.0%) | — | Giữ chính xác định danh; FK logic phải đối chiếu nguồn | Nội bộ theo scope | datauat/b2b_portal_biz_asset_assignment.json |
| biz_asset_assignment | owning_tenant_id | ID node sở hữu dữ liệu | int | Chưa chốt schema từ sample | 0/214 (0.0%) | — | Giữ chính xác định danh; FK logic phải đối chiếu nguồn | Nội bộ theo scope | datauat/b2b_portal_biz_asset_assignment.json |
| biz_asset_assignment | owning_tenant_path | Đường dẫn node sở hữu; lọc cây theo cấu trúc ltree | str | Chưa chốt schema từ sample | 0/214 (0.0%) | — | Kiểm tra theo thực thể; không suy NOT NULL/enum DB chỉ từ mẫu | Nội bộ theo scope | datauat/b2b_portal_biz_asset_assignment.json |
| biz_asset_assignment | role | Vai trò phân công tài sản, ví dụ DRIVER | str | Chưa chốt schema từ sample | 0/214 (0.0%) | DRIVER | Kiểm tra theo thực thể; không suy NOT NULL/enum DB chỉ từ mẫu | Nội bộ theo scope | datauat/b2b_portal_biz_asset_assignment.json |
| biz_asset_assignment | updated_at | Thời điểm cập nhật tại nguồn | str | Chưa chốt schema từ sample | 0/214 (0.0%) | — | Timestamp có timezone; lưu Instant; hiển thị +07 | Nội bộ theo scope | datauat/b2b_portal_biz_asset_assignment.json |
| biz_asset_assignment | vehicle_id | ID xe, đối chiếu biz.vehicle.id | int | Chưa chốt schema từ sample | 0/214 (0.0%) | — | Giữ chính xác định danh; FK logic phải đối chiếu nguồn | Nội bộ theo scope | datauat/b2b_portal_biz_asset_assignment.json |

### biz_driver

| Thực thể | Field | Ý nghĩa | Kiểu JSON quan sát | Bắt buộc schema | NULL quan sát | Enum quan sát | Kiểm tra/đơn vị | Phân loại | Nguồn |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| biz_driver | account_active | Cờ tài khoản nguồn liên quan | bool | Chưa chốt schema từ sample | 0/304 (0.0%) | — | Kiểm tra theo thực thể; không suy NOT NULL/enum DB chỉ từ mẫu | Nội bộ theo scope | datauat/b2b_portal_biz_driver.json |
| biz_driver | active | Cờ hiệu lực ở nguồn, không thay thế kiểm tra khoảng thời gian | bool | Chưa chốt schema từ sample | 0/304 (0.0%) | — | Kiểm tra theo thực thể; không suy NOT NULL/enum DB chỉ từ mẫu | Nội bộ theo scope | datauat/b2b_portal_biz_driver.json |
| biz_driver | branch_path | Path chi nhánh tài xế; không mặc định bằng owning path | chưa suy được (toàn NULL) | Chưa chốt schema từ sample | 304/304 (100.0%) | — | Kiểm tra theo thực thể; không suy NOT NULL/enum DB chỉ từ mẫu | Nội bộ theo scope | datauat/b2b_portal_biz_driver.json |
| biz_driver | country_code | Mã quốc gia của dữ liệu | str | Chưa chốt schema từ sample | 0/304 (0.0%) | id, vn | Kiểm tra theo thực thể; không suy NOT NULL/enum DB chỉ từ mẫu | Nội bộ theo scope | datauat/b2b_portal_biz_driver.json |
| biz_driver | created_at | Thời điểm tạo tại nguồn | str | Chưa chốt schema từ sample | 0/304 (0.0%) | — | Timestamp có timezone; lưu Instant; hiển thị +07 | Nội bộ theo scope | datauat/b2b_portal_biz_driver.json |
| biz_driver | created_by | ID người tạo; không phải tên hiển thị | int | Chưa chốt schema từ sample | 0/304 (0.0%) | — | Kiểm tra theo thực thể; không suy NOT NULL/enum DB chỉ từ mẫu | Nội bộ theo scope | datauat/b2b_portal_biz_driver.json |
| biz_driver | effective_from | Bắt đầu hiệu lực; so sánh Instant đã chuẩn hóa | str | Chưa chốt schema từ sample | 0/304 (0.0%) | — | Timestamp có timezone; lưu Instant; hiển thị +07 | Nội bộ theo scope | datauat/b2b_portal_biz_driver.json |
| biz_driver | effective_until | Kết thúc hiệu lực; NULL thường là chưa kết thúc, cần hợp đồng nguồn | str | Chưa chốt schema từ sample | 303/304 (99.67%) | — | Timestamp có timezone; lưu Instant; hiển thị +07 | Nội bộ theo scope | datauat/b2b_portal_biz_driver.json |
| biz_driver | email | Email liên hệ cá nhân; che theo quyền | str | Chưa chốt schema từ sample | 12/304 (3.95%) | — | Kiểm tra theo thực thể; không suy NOT NULL/enum DB chỉ từ mẫu | PII/hạn chế | datauat/b2b_portal_biz_driver.json |
| biz_driver | first_name | Phần tên trong hồ sơ nguồn; không tự suy từ full_name | str | Chưa chốt schema từ sample | 2/304 (0.66%) | — | Kiểm tra theo thực thể; không suy NOT NULL/enum DB chỉ từ mẫu | PII/hạn chế | datauat/b2b_portal_biz_driver.json |
| biz_driver | full_name | Tên hiển thị tài xế, dữ liệu cá nhân | str | Chưa chốt schema từ sample | 0/304 (0.0%) | — | Kiểm tra theo thực thể; không suy NOT NULL/enum DB chỉ từ mẫu | PII/hạn chế | datauat/b2b_portal_biz_driver.json |
| biz_driver | id | Khóa định danh bản ghi; giữ nguyên BIGINT, không ép qua floating point | int | Chưa chốt schema từ sample | 0/304 (0.0%) | — | Giữ chính xác định danh; FK logic phải đối chiếu nguồn | Nội bộ theo scope | datauat/b2b_portal_biz_driver.json |
| biz_driver | last_name | Phần họ trong hồ sơ nguồn | str | Chưa chốt schema từ sample | 22/304 (7.24%) | — | Kiểm tra theo thực thể; không suy NOT NULL/enum DB chỉ từ mẫu | PII/hạn chế | datauat/b2b_portal_biz_driver.json |
| biz_driver | note | Ghi chú; tránh nhập bí mật và PII ngoài mục đích | str | Chưa chốt schema từ sample | 295/304 (97.04%) | — | Kiểm tra theo thực thể; không suy NOT NULL/enum DB chỉ từ mẫu | Nội bộ theo scope | datauat/b2b_portal_biz_driver.json |
| biz_driver | oneprofile_checked_at | Thời điểm kiểm tra OneProfile | str | Chưa chốt schema từ sample | 23/304 (7.57%) | — | Timestamp có timezone; lưu Instant; hiển thị +07 | Nội bộ theo scope | datauat/b2b_portal_biz_driver.json |
| biz_driver | oneprofile_one_id | Định danh OneID tài xế | str | Chưa chốt schema từ sample | 298/304 (98.03%) | — | Giữ chính xác định danh; FK logic phải đối chiếu nguồn | Nội bộ theo scope | datauat/b2b_portal_biz_driver.json |
| biz_driver | oneprofile_profile_id | ID profile OneProfile; giữ kiểu chuỗi định danh | str | Chưa chốt schema từ sample | 46/304 (15.13%) | — | Giữ chính xác định danh; FK logic phải đối chiếu nguồn | Nội bộ theo scope | datauat/b2b_portal_biz_driver.json |
| biz_driver | oneprofile_sap_id | Mã SAP hồ sơ tài xế | str | Chưa chốt schema từ sample | 34/304 (11.18%) | — | Giữ chính xác định danh; FK logic phải đối chiếu nguồn | Nội bộ theo scope | datauat/b2b_portal_biz_driver.json |
| biz_driver | oneprofile_state | Trạng thái liên kết OneProfile | str | Chưa chốt schema từ sample | 0/304 (0.0%) | LINKED, UNKNOWN | Kiểm tra theo thực thể; không suy NOT NULL/enum DB chỉ từ mẫu | Nội bộ theo scope | datauat/b2b_portal_biz_driver.json |
| biz_driver | organization_id | ID tổ chức pháp nhân; khác tenant_id | int | Chưa chốt schema từ sample | 0/304 (0.0%) | — | Giữ chính xác định danh; FK logic phải đối chiếu nguồn | Nội bộ theo scope | datauat/b2b_portal_biz_driver.json |
| biz_driver | owning_tenant_id | ID node sở hữu dữ liệu | int | Chưa chốt schema từ sample | 0/304 (0.0%) | — | Giữ chính xác định danh; FK logic phải đối chiếu nguồn | Nội bộ theo scope | datauat/b2b_portal_biz_driver.json |
| biz_driver | owning_tenant_path | Đường dẫn node sở hữu; lọc cây theo cấu trúc ltree | str | Chưa chốt schema từ sample | 0/304 (0.0%) | — | Kiểm tra theo thực thể; không suy NOT NULL/enum DB chỉ từ mẫu | Nội bộ theo scope | datauat/b2b_portal_biz_driver.json |
| biz_driver | phone_encrypted | Điện thoại mã hóa; không xuất trực tiếp, không giải mã trong tài liệu | str | Chưa chốt schema từ sample | 0/304 (0.0%) | — | Kiểm tra theo thực thể; không suy NOT NULL/enum DB chỉ từ mẫu | PII/hạn chế | datauat/b2b_portal_biz_driver.json |
| biz_driver | phone_hash | Hash số điện thoại để đối chiếu; vẫn hạn chế truy cập | str | Chưa chốt schema từ sample | 0/304 (0.0%) | — | Kiểm tra theo thực thể; không suy NOT NULL/enum DB chỉ từ mẫu | PII/hạn chế | datauat/b2b_portal_biz_driver.json |
| biz_driver | phone_last4 | Bốn số cuối để nhận diện hạn chế; dữ liệu cá nhân | str | Chưa chốt schema từ sample | 0/304 (0.0%) | — | Kiểm tra theo thực thể; không suy NOT NULL/enum DB chỉ từ mẫu | PII/hạn chế | datauat/b2b_portal_biz_driver.json |
| biz_driver | photo_object_key | Khóa object ảnh; cấp URL có thời hạn qua dịch vụ | str | Chưa chốt schema từ sample | 294/304 (96.71%) | — | Kiểm tra theo thực thể; không suy NOT NULL/enum DB chỉ từ mẫu | PII/hạn chế | datauat/b2b_portal_biz_driver.json |
| biz_driver | status | Trạng thái nghiệp vụ của đúng thực thể; enum thực tế trong cột giá trị | str | Chưa chốt schema từ sample | 0/304 (0.0%) | ACTIVE, SUSPENDED, TERMINATED | Kiểm tra theo thực thể; không suy NOT NULL/enum DB chỉ từ mẫu | Nội bộ theo scope | datauat/b2b_portal_biz_driver.json |
| biz_driver | status_reason | Lý do trạng thái | str | Chưa chốt schema từ sample | 301/304 (99.01%) | khoaaaaaaaaaaaaaaaaaaaaaaaavasdvvvvvvvvvvvvvvvvvvvvvvvvvvvvvvvvvvvvvvvvvvvvvvvvvvvvvvvvvvvvvvvvvvvvvvvvvvvvvvvvvvvvvvvvvvvvvvvvvvvvvvvvvvvvvvvvvvvvvvvvvvvvvvvvvvvvvvv, rtestewat, test | Kiểm tra theo thực thể; không suy NOT NULL/enum DB chỉ từ mẫu | Nội bộ theo scope | datauat/b2b_portal_biz_driver.json |
| biz_driver | updated_at | Thời điểm cập nhật tại nguồn | str | Chưa chốt schema từ sample | 0/304 (0.0%) | — | Timestamp có timezone; lưu Instant; hiển thị +07 | Nội bộ theo scope | datauat/b2b_portal_biz_driver.json |
| biz_driver | updated_by | ID người cập nhật | int | Chưa chốt schema từ sample | 299/304 (98.36%) | — | Kiểm tra theo thực thể; không suy NOT NULL/enum DB chỉ từ mẫu | Nội bộ theo scope | datauat/b2b_portal_biz_driver.json |
| biz_driver | user_account_id | Tài khoản portal liên kết; NULL không có nghĩa không có tài xế | chưa suy được (toàn NULL) | Chưa chốt schema từ sample | 304/304 (100.0%) | — | Giữ chính xác định danh; FK logic phải đối chiếu nguồn | PII/hạn chế | datauat/b2b_portal_biz_driver.json |
| biz_driver | version | Phiên bản phục vụ kiểm soát cập nhật đồng thời ở nguồn | int | Chưa chốt schema từ sample | 0/304 (0.0%) | — | Kiểm tra theo thực thể; không suy NOT NULL/enum DB chỉ từ mẫu | Nội bộ theo scope | datauat/b2b_portal_biz_driver.json |

### biz_odometer_daily

| Thực thể | Field | Ý nghĩa | Kiểu JSON quan sát | Bắt buộc schema | NULL quan sát | Enum quan sát | Kiểm tra/đơn vị | Phân loại | Nguồn |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| biz_odometer_daily | business_date | Ngày nghiệp vụ UTC+7 | str | Chưa chốt schema từ sample | 0/4276 (0.0%) | — | Kiểm tra theo thực thể; không suy NOT NULL/enum DB chỉ từ mẫu | Nội bộ theo scope | telemetry_sample (2)/b2b_portal_biz_odometer_daily.json |
| biz_odometer_daily | country_code | Mã quốc gia của dữ liệu | str | Chưa chốt schema từ sample | 0/4276 (0.0%) | id, vn | Kiểm tra theo thực thể; không suy NOT NULL/enum DB chỉ từ mẫu | Nội bộ theo scope | telemetry_sample (2)/b2b_portal_biz_odometer_daily.json |
| biz_odometer_daily | created_at | Thời điểm tạo tại nguồn | str | Chưa chốt schema từ sample | 0/4276 (0.0%) | — | Timestamp có timezone; lưu Instant; hiển thị +07 | Nội bộ theo scope | telemetry_sample (2)/b2b_portal_biz_odometer_daily.json |
| biz_odometer_daily | data_status | Trạng thái chất lượng; enum riêng theo ODO/snapshot | str | Chưa chốt schema từ sample | 0/4276 (0.0%) | COMPLETE, HOLDER_CHANGED, INVALID_READING, MISSING_END, MISSING_START, NO_DATA, PARTIAL | Kiểm tra theo thực thể; không suy NOT NULL/enum DB chỉ từ mẫu | Nội bộ theo scope | telemetry_sample (2)/b2b_portal_biz_odometer_daily.json |
| biz_odometer_daily | delta_km | Chênh lệch ODO hợp lệ trong ngày, km | float | Chưa chốt schema từ sample | 196/4276 (4.58%) | — | Không âm; NULL nếu nguồn thiếu/không hợp lệ | Nội bộ theo scope | telemetry_sample (2)/b2b_portal_biz_odometer_daily.json |
| biz_odometer_daily | driver_display | Tên tài xế tại bản ghi; không dùng làm khóa join | str | Chưa chốt schema từ sample | 3123/4276 (73.04%) | — | Kiểm tra theo thực thể; không suy NOT NULL/enum DB chỉ từ mẫu | PII/hạn chế | telemetry_sample (2)/b2b_portal_biz_odometer_daily.json |
| biz_odometer_daily | end_odo_km | ODO cuối ngày, km; không lấy số âm hoặc giả 0 | float | Chưa chốt schema từ sample | 194/4276 (4.54%) | — | Kiểm tra theo thực thể; không suy NOT NULL/enum DB chỉ từ mẫu | Nội bộ theo scope | telemetry_sample (2)/b2b_portal_biz_odometer_daily.json |
| biz_odometer_daily | holder_tenant_id | ID tenant giữ xe theo dữ liệu ODO | int | Chưa chốt schema từ sample | 0/4276 (0.0%) | — | Giữ chính xác định danh; FK logic phải đối chiếu nguồn | Nội bộ theo scope | telemetry_sample (2)/b2b_portal_biz_odometer_daily.json |
| biz_odometer_daily | holder_tenant_path | Path tenant giữ xe tại ngày đo | str | Chưa chốt schema từ sample | 0/4276 (0.0%) | — | Kiểm tra theo thực thể; không suy NOT NULL/enum DB chỉ từ mẫu | Nội bộ theo scope | telemetry_sample (2)/b2b_portal_biz_odometer_daily.json |
| biz_odometer_daily | id | Khóa định danh bản ghi; giữ nguyên BIGINT, không ép qua floating point | int | Chưa chốt schema từ sample | 0/4276 (0.0%) | — | Giữ chính xác định danh; FK logic phải đối chiếu nguồn | Nội bộ theo scope | telemetry_sample (2)/b2b_portal_biz_odometer_daily.json |
| biz_odometer_daily | note | Ghi chú; tránh nhập bí mật và PII ngoài mục đích | str | Chưa chốt schema từ sample | 4270/4276 (99.86%) | — | Kiểm tra theo thực thể; không suy NOT NULL/enum DB chỉ từ mẫu | Nội bộ theo scope | telemetry_sample (2)/b2b_portal_biz_odometer_daily.json |
| biz_odometer_daily | organization_id | ID tổ chức pháp nhân; khác tenant_id | int | Chưa chốt schema từ sample | 0/4276 (0.0%) | — | Giữ chính xác định danh; FK logic phải đối chiếu nguồn | Nội bộ theo scope | telemetry_sample (2)/b2b_portal_biz_odometer_daily.json |
| biz_odometer_daily | plate_number | Biển số được sao chép vào bản ghi nghiệp vụ; đối chiếu license_plate | str | Chưa chốt schema từ sample | 4255/4276 (99.51%) | — | Kiểm tra theo thực thể; không suy NOT NULL/enum DB chỉ từ mẫu | PII/hạn chế | telemetry_sample (2)/b2b_portal_biz_odometer_daily.json |
| biz_odometer_daily | source_tag | Nhãn nguồn/phiên bản bộ sinh dữ liệu | str | Chưa chốt schema từ sample | 0/4276 (0.0%) | sim-v1 | Kiểm tra theo thực thể; không suy NOT NULL/enum DB chỉ từ mẫu | Nội bộ theo scope | telemetry_sample (2)/b2b_portal_biz_odometer_daily.json |
| biz_odometer_daily | start_odo_km | ODO đầu ngày, km; NULL khi thiếu bản tin hợp lệ | float | Chưa chốt schema từ sample | 194/4276 (4.54%) | — | Kiểm tra theo thực thể; không suy NOT NULL/enum DB chỉ từ mẫu | Nội bộ theo scope | telemetry_sample (2)/b2b_portal_biz_odometer_daily.json |
| biz_odometer_daily | updated_at | Thời điểm cập nhật tại nguồn | str | Chưa chốt schema từ sample | 0/4276 (0.0%) | — | Timestamp có timezone; lưu Instant; hiển thị +07 | Nội bộ theo scope | telemetry_sample (2)/b2b_portal_biz_odometer_daily.json |
| biz_odometer_daily | vehicle_id | ID xe, đối chiếu biz.vehicle.id | int | Chưa chốt schema từ sample | 0/4276 (0.0%) | — | Giữ chính xác định danh; FK logic phải đối chiếu nguồn | Nội bộ theo scope | telemetry_sample (2)/b2b_portal_biz_odometer_daily.json |
| biz_odometer_daily | vin | Số khung/định danh VIN nguồn; có giá trị legacy ngắn | str | Chưa chốt schema từ sample | 0/4276 (0.0%) | — | Kiểm tra theo thực thể; không suy NOT NULL/enum DB chỉ từ mẫu | Nội bộ theo scope | telemetry_sample (2)/b2b_portal_biz_odometer_daily.json |

### biz_trip

| Thực thể | Field | Ý nghĩa | Kiểu JSON quan sát | Bắt buộc schema | NULL quan sát | Enum quan sát | Kiểm tra/đơn vị | Phân loại | Nguồn |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| biz_trip | created_at | Thời điểm tạo tại nguồn | str | Chưa chốt schema từ sample | 0/4710 (0.0%) | — | Timestamp có timezone; lưu Instant; hiển thị +07 | Nội bộ theo scope | telemetry_sample (2)/b2b_portal_biz_trip.json |
| biz_trip | data_quality | Chất lượng chuyến đi GOOD/PARTIAL theo sample | str | Chưa chốt schema từ sample | 0/4710 (0.0%) | GOOD, PARTIAL | Kiểm tra theo thực thể; không suy NOT NULL/enum DB chỉ từ mẫu | Nội bộ theo scope | telemetry_sample (2)/b2b_portal_biz_trip.json |
| biz_trip | distance_km | Quãng đường km; ngữ nghĩa theo trip/snapshot | float | Chưa chốt schema từ sample | 2/4710 (0.04%) | — | Không âm; NULL nếu nguồn thiếu/không hợp lệ | Nội bộ theo scope | telemetry_sample (2)/b2b_portal_biz_trip.json |
| biz_trip | driver_display | Tên tài xế tại bản ghi; không dùng làm khóa join | str | Chưa chốt schema từ sample | 0/4710 (0.0%) | — | Kiểm tra theo thực thể; không suy NOT NULL/enum DB chỉ từ mẫu | PII/hạn chế | telemetry_sample (2)/b2b_portal_biz_trip.json |
| biz_trip | driver_user_id | ID user tài xế, NULL toàn bộ sample; dùng driver_id khi cần identity nghiệp vụ | chưa suy được (toàn NULL) | Chưa chốt schema từ sample | 4710/4710 (100.0%) | — | Giữ chính xác định danh; FK logic phải đối chiếu nguồn | PII/hạn chế | telemetry_sample (2)/b2b_portal_biz_trip.json |
| biz_trip | duration_seconds | Thời lượng chuyến theo giây | int | Chưa chốt schema từ sample | 2/4710 (0.04%) | — | Không âm; NULL nếu nguồn thiếu/không hợp lệ | Nội bộ theo scope | telemetry_sample (2)/b2b_portal_biz_trip.json |
| biz_trip | end_lat | Vĩ độ điểm cuối, độ thập phân | float | Chưa chốt schema từ sample | 2/4710 (0.04%) | — | −90..90 độ; hạn chế theo dõi vị trí | PII/hạn chế | telemetry_sample (2)/b2b_portal_biz_trip.json |
| biz_trip | end_lng | Kinh độ điểm cuối, độ thập phân | float | Chưa chốt schema từ sample | 2/4710 (0.04%) | — | −180..180 độ; hạn chế theo dõi vị trí | PII/hạn chế | telemetry_sample (2)/b2b_portal_biz_trip.json |
| biz_trip | ended_at | Kết thúc chuyến; NULL nếu chưa đủ dữ liệu | str | Chưa chốt schema từ sample | 2/4710 (0.04%) | — | Timestamp có timezone; lưu Instant; hiển thị +07 | Nội bộ theo scope | telemetry_sample (2)/b2b_portal_biz_trip.json |
| biz_trip | id | Khóa định danh bản ghi; giữ nguyên BIGINT, không ép qua floating point | int | Chưa chốt schema từ sample | 0/4710 (0.0%) | — | Giữ chính xác định danh; FK logic phải đối chiếu nguồn | Nội bộ theo scope | telemetry_sample (2)/b2b_portal_biz_trip.json |
| biz_trip | organization_id | ID tổ chức pháp nhân; khác tenant_id | int | Chưa chốt schema từ sample | 0/4710 (0.0%) | — | Giữ chính xác định danh; FK logic phải đối chiếu nguồn | Nội bộ theo scope | telemetry_sample (2)/b2b_portal_biz_trip.json |
| biz_trip | owning_tenant_path | Đường dẫn node sở hữu; lọc cây theo cấu trúc ltree | str | Chưa chốt schema từ sample | 0/4710 (0.0%) | — | Kiểm tra theo thực thể; không suy NOT NULL/enum DB chỉ từ mẫu | Nội bộ theo scope | telemetry_sample (2)/b2b_portal_biz_trip.json |
| biz_trip | plate_number | Biển số được sao chép vào bản ghi nghiệp vụ; đối chiếu license_plate | str | Chưa chốt schema từ sample | 4675/4710 (99.26%) | — | Kiểm tra theo thực thể; không suy NOT NULL/enum DB chỉ từ mẫu | PII/hạn chế | telemetry_sample (2)/b2b_portal_biz_trip.json |
| biz_trip | route_polyline | Đường đi encoded polyline; tọa độ mẫu giả lập | str | Chưa chốt schema từ sample | 0/4710 (0.0%) | — | Kiểm tra theo thực thể; không suy NOT NULL/enum DB chỉ từ mẫu | PII/hạn chế | telemetry_sample (2)/b2b_portal_biz_trip.json |
| biz_trip | start_lat | Vĩ độ điểm đầu, độ thập phân, −90..90 | float | Chưa chốt schema từ sample | 0/4710 (0.0%) | — | −90..90 độ; hạn chế theo dõi vị trí | PII/hạn chế | telemetry_sample (2)/b2b_portal_biz_trip.json |
| biz_trip | start_lng | Kinh độ điểm đầu, độ thập phân, −180..180 | float | Chưa chốt schema từ sample | 0/4710 (0.0%) | — | −180..180 độ; hạn chế theo dõi vị trí | PII/hạn chế | telemetry_sample (2)/b2b_portal_biz_trip.json |
| biz_trip | started_at | Bắt đầu chuyến, timestamp có offset | str | Chưa chốt schema từ sample | 0/4710 (0.0%) | — | Timestamp có timezone; lưu Instant; hiển thị +07 | Nội bộ theo scope | telemetry_sample (2)/b2b_portal_biz_trip.json |
| biz_trip | status | Trạng thái nghiệp vụ của đúng thực thể; enum thực tế trong cột giá trị | str | Chưa chốt schema từ sample | 0/4710 (0.0%) | COMPLETED, INCOMPLETE | Kiểm tra theo thực thể; không suy NOT NULL/enum DB chỉ từ mẫu | Nội bộ theo scope | telemetry_sample (2)/b2b_portal_biz_trip.json |
| biz_trip | vehicle_id | ID xe, đối chiếu biz.vehicle.id | int | Chưa chốt schema từ sample | 0/4710 (0.0%) | — | Giữ chính xác định danh; FK logic phải đối chiếu nguồn | Nội bộ theo scope | telemetry_sample (2)/b2b_portal_biz_trip.json |
| biz_trip | vin | Số khung/định danh VIN nguồn; có giá trị legacy ngắn | str | Chưa chốt schema từ sample | 0/4710 (0.0%) | — | Kiểm tra theo thực thể; không suy NOT NULL/enum DB chỉ từ mẫu | Nội bộ theo scope | telemetry_sample (2)/b2b_portal_biz_trip.json |

### biz_vehicle

| Thực thể | Field | Ý nghĩa | Kiểu JSON quan sát | Bắt buộc schema | NULL quan sát | Enum quan sát | Kiểm tra/đơn vị | Phân loại | Nguồn |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| biz_vehicle | battery_serial | Serial pin đơn legacy; đối chiếu mảng, không chọn tùy ý | str | Chưa chốt schema từ sample | 34/168 (20.24%) | — | Kiểm tra theo thực thể; không suy NOT NULL/enum DB chỉ từ mẫu | Nội bộ theo scope | datauat/b2b_portal_biz_vehicle.json |
| biz_vehicle | battery_serials | Mảng serial pin; không ép thành một pin duy nhất | list | Chưa chốt schema từ sample | 9/168 (5.36%) | — | Kiểm tra theo thực thể; không suy NOT NULL/enum DB chỉ từ mẫu | Nội bộ theo scope | datauat/b2b_portal_biz_vehicle.json |
| biz_vehicle | color | Màu xe | str | Chưa chốt schema từ sample | 137/168 (81.55%) | — | Kiểm tra theo thực thể; không suy NOT NULL/enum DB chỉ từ mẫu | Nội bộ theo scope | datauat/b2b_portal_biz_vehicle.json |
| biz_vehicle | contract_number | Số hợp đồng; hạn chế truy cập theo mục đích | str | Chưa chốt schema từ sample | 13/168 (7.74%) | — | Kiểm tra theo thực thể; không suy NOT NULL/enum DB chỉ từ mẫu | Nội bộ theo scope | datauat/b2b_portal_biz_vehicle.json |
| biz_vehicle | country_code | Mã quốc gia của dữ liệu | str | Chưa chốt schema từ sample | 0/168 (0.0%) | id, vn | Kiểm tra theo thực thể; không suy NOT NULL/enum DB chỉ từ mẫu | Nội bộ theo scope | datauat/b2b_portal_biz_vehicle.json |
| biz_vehicle | created_at | Thời điểm tạo tại nguồn | str | Chưa chốt schema từ sample | 0/168 (0.0%) | — | Timestamp có timezone; lưu Instant; hiển thị +07 | Nội bộ theo scope | datauat/b2b_portal_biz_vehicle.json |
| biz_vehicle | delivery_date | Thời điểm giao xe; không đồng nghĩa ngày tạo bản ghi | str | Chưa chốt schema từ sample | 10/168 (5.95%) | — | Kiểm tra theo thực thể; không suy NOT NULL/enum DB chỉ từ mẫu | Nội bộ theo scope | datauat/b2b_portal_biz_vehicle.json |
| biz_vehicle | exterior_color_code | Mã màu ngoại thất | str | Chưa chốt schema từ sample | 153/168 (91.07%) | — | Kiểm tra theo thực thể; không suy NOT NULL/enum DB chỉ từ mẫu | Nội bộ theo scope | datauat/b2b_portal_biz_vehicle.json |
| biz_vehicle | holder_id | Định danh người/đơn vị giữ xe nguồn | str | Chưa chốt schema từ sample | 24/168 (14.29%) | — | Giữ chính xác định danh; FK logic phải đối chiếu nguồn | Nội bộ theo scope | datauat/b2b_portal_biz_vehicle.json |
| biz_vehicle | holder_type | Mã loại holder; cần từ điển mã nhà cung cấp | int | Chưa chốt schema từ sample | 24/168 (14.29%) | — | Kiểm tra theo thực thể; không suy NOT NULL/enum DB chỉ từ mẫu | Nội bộ theo scope | datauat/b2b_portal_biz_vehicle.json |
| biz_vehicle | id | Khóa định danh bản ghi; giữ nguyên BIGINT, không ép qua floating point | int | Chưa chốt schema từ sample | 0/168 (0.0%) | — | Giữ chính xác định danh; FK logic phải đối chiếu nguồn | Nội bộ theo scope | datauat/b2b_portal_biz_vehicle.json |
| biz_vehicle | interior_color | Tên màu nội thất | str | Chưa chốt schema từ sample | 154/168 (91.67%) | — | Kiểm tra theo thực thể; không suy NOT NULL/enum DB chỉ từ mẫu | Nội bộ theo scope | datauat/b2b_portal_biz_vehicle.json |
| biz_vehicle | interior_color_code | Mã màu nội thất | str | Chưa chốt schema từ sample | 154/168 (91.67%) | — | Kiểm tra theo thực thể; không suy NOT NULL/enum DB chỉ từ mẫu | Nội bộ theo scope | datauat/b2b_portal_biz_vehicle.json |
| biz_vehicle | invoice_number | Số hóa đơn nguồn | str | Chưa chốt schema từ sample | 143/168 (85.12%) | — | Kiểm tra theo thực thể; không suy NOT NULL/enum DB chỉ từ mẫu | Nội bộ theo scope | datauat/b2b_portal_biz_vehicle.json |
| biz_vehicle | last_synced_at | Lần đồng bộ gần nhất, khác thời gian telemetry | str | Chưa chốt schema từ sample | 16/168 (9.52%) | — | Timestamp có timezone; lưu Instant; hiển thị +07 | Nội bộ theo scope | datauat/b2b_portal_biz_vehicle.json |
| biz_vehicle | license_plate | Biển số xe; có thể chưa đăng ký | str | Chưa chốt schema từ sample | 166/168 (98.81%) | — | Kiểm tra theo thực thể; không suy NOT NULL/enum DB chỉ từ mẫu | PII/hạn chế | datauat/b2b_portal_biz_vehicle.json |
| biz_vehicle | lock_state | Trạng thái khóa đọc từ nguồn; không phải lệnh khóa | str | Chưa chốt schema từ sample | 0/168 (0.0%) | UNLOCKED | Kiểm tra theo thực thể; không suy NOT NULL/enum DB chỉ từ mẫu | Nội bộ theo scope | datauat/b2b_portal_biz_vehicle.json |
| biz_vehicle | manager_id | Định danh đơn vị/người quản lý | str | Chưa chốt schema từ sample | 26/168 (15.48%) | — | Giữ chính xác định danh; FK logic phải đối chiếu nguồn | Nội bộ theo scope | datauat/b2b_portal_biz_vehicle.json |
| biz_vehicle | manager_sap_id | Mã SAP người quản lý | chưa suy được (toàn NULL) | Chưa chốt schema từ sample | 168/168 (100.0%) | — | Giữ chính xác định danh; FK logic phải đối chiếu nguồn | Nội bộ theo scope | datauat/b2b_portal_biz_vehicle.json |
| biz_vehicle | model_code | Mã model do nguồn cung cấp | str | Chưa chốt schema từ sample | 0/168 (0.0%) | EA15_2023, EB15_2020, EB15_2023, EC15_2023, EC1V_2025, EH7M_2025, EI23_2025, EM1V_2025, ESMA3LMHWHR, ESNE2LHLBAR, EVO-200, Evo MAX, FELIZ, Feliz, PD1U_2023, PE1U_2023, VIPER | Kiểm tra theo thực thể; không suy NOT NULL/enum DB chỉ từ mẫu | Nội bộ theo scope | datauat/b2b_portal_biz_vehicle.json |
| biz_vehicle | model_year | Năm model | int | Chưa chốt schema từ sample | 17/168 (10.12%) | 2022, 2025, 2026 | Kiểm tra theo thực thể; không suy NOT NULL/enum DB chỉ từ mẫu | Nội bộ theo scope | datauat/b2b_portal_biz_vehicle.json |
| biz_vehicle | note | Ghi chú; tránh nhập bí mật và PII ngoài mục đích | str | Chưa chốt schema từ sample | 167/168 (99.4%) | — | Kiểm tra theo thực thể; không suy NOT NULL/enum DB chỉ từ mẫu | Nội bộ theo scope | datauat/b2b_portal_biz_vehicle.json |
| biz_vehicle | org_oneid | Định danh tổ chức ở OneID | str | Chưa chốt schema từ sample | 24/168 (14.29%) | — | Kiểm tra theo thực thể; không suy NOT NULL/enum DB chỉ từ mẫu | Nội bộ theo scope | datauat/b2b_portal_biz_vehicle.json |
| biz_vehicle | organization_id | ID tổ chức pháp nhân; khác tenant_id | int | Chưa chốt schema từ sample | 0/168 (0.0%) | — | Giữ chính xác định danh; FK logic phải đối chiếu nguồn | Nội bộ theo scope | datauat/b2b_portal_biz_vehicle.json |
| biz_vehicle | owner | Định danh chủ sở hữu từ nguồn | str | Chưa chốt schema từ sample | 24/168 (14.29%) | — | Kiểm tra theo thực thể; không suy NOT NULL/enum DB chỉ từ mẫu | Nội bộ theo scope | datauat/b2b_portal_biz_vehicle.json |
| biz_vehicle | owner_sap_id | Mã SAP chủ sở hữu | chưa suy được (toàn NULL) | Chưa chốt schema từ sample | 168/168 (100.0%) | — | Giữ chính xác định danh; FK logic phải đối chiếu nguồn | Nội bộ theo scope | datauat/b2b_portal_biz_vehicle.json |
| biz_vehicle | owning_tenant_id | ID node sở hữu dữ liệu | int | Chưa chốt schema từ sample | 0/168 (0.0%) | — | Giữ chính xác định danh; FK logic phải đối chiếu nguồn | Nội bộ theo scope | datauat/b2b_portal_biz_vehicle.json |
| biz_vehicle | owning_tenant_path | Đường dẫn node sở hữu; lọc cây theo cấu trúc ltree | str | Chưa chốt schema từ sample | 0/168 (0.0%) | — | Kiểm tra theo thực thể; không suy NOT NULL/enum DB chỉ từ mẫu | Nội bộ theo scope | datauat/b2b_portal_biz_vehicle.json |
| biz_vehicle | product_name | Tên dòng sản phẩm | str | Chưa chốt schema từ sample | 0/168 (0.0%) | — | Kiểm tra theo thực thể; không suy NOT NULL/enum DB chỉ từ mẫu | Nội bộ theo scope | datauat/b2b_portal_biz_vehicle.json |
| biz_vehicle | product_type | Loại sản phẩm nguồn; không tự áp enum nhà sản xuất khác | str | Chưa chốt schema từ sample | 24/168 (14.29%) | ZFG, ZVEH | Kiểm tra theo thực thể; không suy NOT NULL/enum DB chỉ từ mẫu | Nội bộ theo scope | datauat/b2b_portal_biz_vehicle.json |
| biz_vehicle | product_version | Tên phiên bản sản phẩm | str | Chưa chốt schema từ sample | 154/168 (91.67%) | — | Kiểm tra theo thực thể; không suy NOT NULL/enum DB chỉ từ mẫu | Nội bộ theo scope | datauat/b2b_portal_biz_vehicle.json |
| biz_vehicle | product_version_code | Mã phiên bản sản phẩm | str | Chưa chốt schema từ sample | 154/168 (91.67%) | — | Kiểm tra theo thực thể; không suy NOT NULL/enum DB chỉ từ mẫu | Nội bộ theo scope | datauat/b2b_portal_biz_vehicle.json |
| biz_vehicle | showroom | Tên điểm bán/giao xe | str | Chưa chốt schema từ sample | 6/168 (3.57%) | — | Kiểm tra theo thực thể; không suy NOT NULL/enum DB chỉ từ mẫu | Nội bộ theo scope | datauat/b2b_portal_biz_vehicle.json |
| biz_vehicle | showroom_id | Mã điểm bán/giao xe | str | Chưa chốt schema từ sample | 6/168 (3.57%) | — | Giữ chính xác định danh; FK logic phải đối chiếu nguồn | Nội bộ theo scope | datauat/b2b_portal_biz_vehicle.json |
| biz_vehicle | sold_at | Thời điểm bán/chuyển nhượng nguồn | str | Chưa chốt schema từ sample | 147/168 (87.5%) | — | Timestamp có timezone; lưu Instant; hiển thị +07 | Nội bộ theo scope | datauat/b2b_portal_biz_vehicle.json |
| biz_vehicle | status | Trạng thái nghiệp vụ của đúng thực thể; enum thực tế trong cột giá trị | str | Chưa chốt schema từ sample | 0/168 (0.0%) | MAINTENANCE, OPERATIONAL, RETIRED | Kiểm tra theo thực thể; không suy NOT NULL/enum DB chỉ từ mẫu | Nội bộ theo scope | datauat/b2b_portal_biz_vehicle.json |
| biz_vehicle | status_reason | Lý do trạng thái | str | Chưa chốt schema từ sample | 166/168 (98.81%) | không thcihs, êtst | Kiểm tra theo thực thể; không suy NOT NULL/enum DB chỉ từ mẫu | Nội bộ theo scope | datauat/b2b_portal_biz_vehicle.json |
| biz_vehicle | sync_status | Trạng thái đồng bộ hồ sơ nguồn | str | Chưa chốt schema từ sample | 16/168 (9.52%) | DETACHED, LINKED | Kiểm tra theo thực thể; không suy NOT NULL/enum DB chỉ từ mẫu | Nội bộ theo scope | datauat/b2b_portal_biz_vehicle.json |
| biz_vehicle | updated_at | Thời điểm cập nhật tại nguồn | str | Chưa chốt schema từ sample | 0/168 (0.0%) | — | Timestamp có timezone; lưu Instant; hiển thị +07 | Nội bộ theo scope | datauat/b2b_portal_biz_vehicle.json |
| biz_vehicle | vf_division | Mã division nguồn; cần danh mục chính thức | str | Chưa chốt schema từ sample | 24/168 (14.29%) | — | Kiểm tra theo thực thể; không suy NOT NULL/enum DB chỉ từ mẫu | Nội bộ theo scope | datauat/b2b_portal_biz_vehicle.json |
| biz_vehicle | vin | Số khung/định danh VIN nguồn; có giá trị legacy ngắn | str | Chưa chốt schema từ sample | 0/168 (0.0%) | — | Kiểm tra theo thực thể; không suy NOT NULL/enum DB chỉ từ mẫu | Nội bộ theo scope | datauat/b2b_portal_biz_vehicle.json |
| biz_vehicle | warranty_expiration_date | Ngày hết hạn bảo hành | str | Chưa chốt schema từ sample | 138/168 (82.14%) | — | Kiểm tra theo thực thể; không suy NOT NULL/enum DB chỉ từ mẫu | Nội bộ theo scope | datauat/b2b_portal_biz_vehicle.json |
| biz_vehicle | warranty_mileage | Giới hạn bảo hành theo km; xác nhận đơn vị nguồn | str | Chưa chốt schema từ sample | 145/168 (86.31%) | — | Kiểm tra theo thực thể; không suy NOT NULL/enum DB chỉ từ mẫu | Nội bộ theo scope | datauat/b2b_portal_biz_vehicle.json |
| biz_vehicle | warranty_start_date | Ngày bắt đầu bảo hành | str | Chưa chốt schema từ sample | 138/168 (82.14%) | — | Kiểm tra theo thực thể; không suy NOT NULL/enum DB chỉ từ mẫu | Nội bộ theo scope | datauat/b2b_portal_biz_vehicle.json |
| biz_vehicle | years_of_warranty | Số năm bảo hành theo nguồn | str | Chưa chốt schema từ sample | 142/168 (84.52%) | — | Kiểm tra theo thực thể; không suy NOT NULL/enum DB chỉ từ mẫu | Nội bộ theo scope | datauat/b2b_portal_biz_vehicle.json |

### biz_vehicle_battery_telemetry

| Thực thể | Field | Ý nghĩa | Kiểu JSON quan sát | Bắt buộc schema | NULL quan sát | Enum quan sát | Kiểm tra/đơn vị | Phân loại | Nguồn |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| biz_vehicle_battery_telemetry | cell_temp_max_c | Nhiệt cell lớn nhất, °C | float | Chưa chốt schema từ sample | 0/163 (0.0%) | — | Kiểm tra theo thực thể; không suy NOT NULL/enum DB chỉ từ mẫu | Nội bộ theo scope | telemetry_sample (2)/b2b_portal_biz_vehicle_battery_telemetry.json |
| biz_vehicle_battery_telemetry | cell_temp_min_c | Nhiệt cell nhỏ nhất, °C | float | Chưa chốt schema từ sample | 0/163 (0.0%) | — | Kiểm tra theo thực thể; không suy NOT NULL/enum DB chỉ từ mẫu | Nội bộ theo scope | telemetry_sample (2)/b2b_portal_biz_vehicle_battery_telemetry.json |
| biz_vehicle_battery_telemetry | cell_voltage_max_mv | Điện áp cell lớn nhất, mV | int | Chưa chốt schema từ sample | 0/163 (0.0%) | — | Kiểm tra theo thực thể; không suy NOT NULL/enum DB chỉ từ mẫu | Nội bộ theo scope | telemetry_sample (2)/b2b_portal_biz_vehicle_battery_telemetry.json |
| biz_vehicle_battery_telemetry | cell_voltage_min_mv | Điện áp cell nhỏ nhất, mV | int | Chưa chốt schema từ sample | 0/163 (0.0%) | — | Kiểm tra theo thực thể; không suy NOT NULL/enum DB chỉ từ mẫu | Nội bộ theo scope | telemetry_sample (2)/b2b_portal_biz_vehicle_battery_telemetry.json |
| biz_vehicle_battery_telemetry | charge_cycles | Số chu kỳ sạc; cần xác nhận định nghĩa equivalent cycle nguồn | int | Chưa chốt schema từ sample | 0/163 (0.0%) | — | Không âm; NULL nếu nguồn thiếu/không hợp lệ | Nội bộ theo scope | telemetry_sample (2)/b2b_portal_biz_vehicle_battery_telemetry.json |
| biz_vehicle_battery_telemetry | charge_mode | Chế độ sạc nguồn | str | Chưa chốt schema từ sample | 0/163 (0.0%) | NORMAL | Kiểm tra theo thực thể; không suy NOT NULL/enum DB chỉ từ mẫu | Nội bộ theo scope | telemetry_sample (2)/b2b_portal_biz_vehicle_battery_telemetry.json |
| biz_vehicle_battery_telemetry | charge_state | Trạng thái sạc hiện tại | str | Chưa chốt schema từ sample | 0/163 (0.0%) | CC, IDLE | Kiểm tra theo thực thể; không suy NOT NULL/enum DB chỉ từ mẫu | Nội bộ theo scope | telemetry_sample (2)/b2b_portal_biz_vehicle_battery_telemetry.json |
| biz_vehicle_battery_telemetry | charging | Cờ đang sạc; không phải một giao dịch thanh toán | bool | Chưa chốt schema từ sample | 0/163 (0.0%) | — | Kiểm tra theo thực thể; không suy NOT NULL/enum DB chỉ từ mẫu | Nội bộ theo scope | telemetry_sample (2)/b2b_portal_biz_vehicle_battery_telemetry.json |
| biz_vehicle_battery_telemetry | pack_current_a | Dòng pack, A; dương=sạc/âm=xả trong bộ mẫu | float | Chưa chốt schema từ sample | 0/163 (0.0%) | — | Kiểm tra theo thực thể; không suy NOT NULL/enum DB chỉ từ mẫu | Nội bộ theo scope | telemetry_sample (2)/b2b_portal_biz_vehicle_battery_telemetry.json |
| biz_vehicle_battery_telemetry | pack_voltage_v | Điện áp pack, V | float | Chưa chốt schema từ sample | 0/163 (0.0%) | — | Kiểm tra theo thực thể; không suy NOT NULL/enum DB chỉ từ mẫu | Nội bộ theo scope | telemetry_sample (2)/b2b_portal_biz_vehicle_battery_telemetry.json |
| biz_vehicle_battery_telemetry | protection_codes | Danh sách/mã bảo vệ nguồn; giải mã theo firmware | str | Chưa chốt schema từ sample | 162/163 (99.39%) | — | Kiểm tra theo thực thể; không suy NOT NULL/enum DB chỉ từ mẫu | Nội bộ theo scope | telemetry_sample (2)/b2b_portal_biz_vehicle_battery_telemetry.json |
| biz_vehicle_battery_telemetry | protection_status | Mức bảo vệ NORMAL/WARNING/FAULT nguồn | str | Chưa chốt schema từ sample | 0/163 (0.0%) | NORMAL, WARNING | Kiểm tra theo thực thể; không suy NOT NULL/enum DB chỉ từ mẫu | Nội bộ theo scope | telemetry_sample (2)/b2b_portal_biz_vehicle_battery_telemetry.json |
| biz_vehicle_battery_telemetry | recorded_at | Thời điểm đo pin; dùng đánh giá freshness | str | Chưa chốt schema từ sample | 0/163 (0.0%) | — | Timestamp có timezone; lưu Instant; hiển thị +07 | Nội bộ theo scope | telemetry_sample (2)/b2b_portal_biz_vehicle_battery_telemetry.json |
| biz_vehicle_battery_telemetry | soc_pct | Mức pin khả dụng %, miền 0..100; khác SOH | float | Chưa chốt schema từ sample | 0/163 (0.0%) | — | 0..100 %, giữ NULL; raw phải scale trước kiểm tra | Nội bộ theo scope | telemetry_sample (2)/b2b_portal_biz_vehicle_battery_telemetry.json |
| biz_vehicle_battery_telemetry | soh_pct | Sức khỏe pin %, miền 0..100; NULL không phải pin tốt | float | Chưa chốt schema từ sample | 0/163 (0.0%) | — | 0..100 %, giữ NULL; raw phải scale trước kiểm tra | Nội bộ theo scope | telemetry_sample (2)/b2b_portal_biz_vehicle_battery_telemetry.json |
| biz_vehicle_battery_telemetry | updated_at | Thời điểm cập nhật tại nguồn | str | Chưa chốt schema từ sample | 0/163 (0.0%) | — | Timestamp có timezone; lưu Instant; hiển thị +07 | Nội bộ theo scope | telemetry_sample (2)/b2b_portal_biz_vehicle_battery_telemetry.json |
| biz_vehicle_battery_telemetry | vehicle_id | ID xe, đối chiếu biz.vehicle.id | int | Chưa chốt schema từ sample | 0/163 (0.0%) | — | Giữ chính xác định danh; FK logic phải đối chiếu nguồn | Nội bộ theo scope | telemetry_sample (2)/b2b_portal_biz_vehicle_battery_telemetry.json |

### telemetry_daily_rollup_expected

| Thực thể | Field | Ý nghĩa | Kiểu JSON quan sát | Bắt buộc schema | NULL quan sát | Enum quan sát | Kiểm tra/đơn vị | Phân loại | Nguồn |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| telemetry_daily_rollup_expected | avg_distance_km | Trung bình km trên xe có distance hợp lệ | float | Chưa chốt schema từ sample | 0/622 (0.0%) | — | Kiểm tra theo thực thể; không suy NOT NULL/enum DB chỉ từ mẫu | Nội bộ theo scope | telemetry_sample (2)/telemetry_daily_rollup_expected.json |
| telemetry_daily_rollup_expected | avg_trip_distance_km | Km trung bình chuyến COMPLETED | float | Chưa chốt schema từ sample | 313/622 (50.32%) | — | Kiểm tra theo thực thể; không suy NOT NULL/enum DB chỉ từ mẫu | Nội bộ theo scope | telemetry_sample (2)/telemetry_daily_rollup_expected.json |
| telemetry_daily_rollup_expected | reporting_rate | Tỷ lệ báo tin: sample 0–100, API daily 0–1; không dùng lẫn | float | Chưa chốt schema từ sample | 0/622 (0.0%) | — | Kiểm tra theo thực thể; không suy NOT NULL/enum DB chỉ từ mẫu | Nội bộ theo scope | telemetry_sample (2)/telemetry_daily_rollup_expected.json |
| telemetry_daily_rollup_expected | scope_path | Node báo cáo đã gồm con theo chế độ quyền | str | Chưa chốt schema từ sample | 0/622 (0.0%) | — | Kiểm tra theo thực thể; không suy NOT NULL/enum DB chỉ từ mẫu | Nội bộ theo scope | telemetry_sample (2)/telemetry_daily_rollup_expected.json |
| telemetry_daily_rollup_expected | snapshot_date | Ngày snapshot UTC+7 | str | Chưa chốt schema từ sample | 0/622 (0.0%) | — | Kiểm tra theo thực thể; không suy NOT NULL/enum DB chỉ từ mẫu | Nội bộ theo scope | telemetry_sample (2)/telemetry_daily_rollup_expected.json |
| telemetry_daily_rollup_expected | total_distance_km | Tổng km hợp lệ, bỏ NULL | float | Chưa chốt schema từ sample | 0/622 (0.0%) | — | Kiểm tra theo thực thể; không suy NOT NULL/enum DB chỉ từ mẫu | Nội bộ theo scope | telemetry_sample (2)/telemetry_daily_rollup_expected.json |
| telemetry_daily_rollup_expected | total_trips | Tổng chuyến theo phạm vi/ngày | int | Chưa chốt schema từ sample | 0/622 (0.0%) | — | Kiểm tra theo thực thể; không suy NOT NULL/enum DB chỉ từ mẫu | Nội bộ theo scope | telemetry_sample (2)/telemetry_daily_rollup_expected.json |
| telemetry_daily_rollup_expected | vehicles_reporting | Số xe có báo tin; phải chọn đúng định nghĩa sample hoặc API | int | Chưa chốt schema từ sample | 0/622 (0.0%) | — | Kiểm tra theo thực thể; không suy NOT NULL/enum DB chỉ từ mẫu | Nội bộ theo scope | telemetry_sample (2)/telemetry_daily_rollup_expected.json |
| telemetry_daily_rollup_expected | vehicles_silent | Số xe im lặng theo định nghĩa của nguồn | int | Chưa chốt schema từ sample | 0/622 (0.0%) | — | Kiểm tra theo thực thể; không suy NOT NULL/enum DB chỉ từ mẫu | Nội bộ theo scope | telemetry_sample (2)/telemetry_daily_rollup_expected.json |
| telemetry_daily_rollup_expected | vehicles_temp_alert | Số xe có nhiệt vượt 55°C trong định nghĩa tương ứng | int | Chưa chốt schema từ sample | 0/622 (0.0%) | — | Kiểm tra theo thực thể; không suy NOT NULL/enum DB chỉ từ mẫu | Nội bộ theo scope | telemetry_sample (2)/telemetry_daily_rollup_expected.json |
| telemetry_daily_rollup_expected | vehicles_total | Số xe mẫu số trong scope/ngày, gồm cả RETIRED | int | Chưa chốt schema từ sample | 0/622 (0.0%) | — | Kiểm tra theo thực thể; không suy NOT NULL/enum DB chỉ từ mẫu | Nội bộ theo scope | telemetry_sample (2)/telemetry_daily_rollup_expected.json |

### telemetry_daily_snapshot_expected

| Thực thể | Field | Ý nghĩa | Kiểu JSON quan sát | Bắt buộc schema | NULL quan sát | Enum quan sát | Kiểm tra/đơn vị | Phân loại | Nguồn |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| telemetry_daily_snapshot_expected | cell_temp_max_c | Nhiệt cell lớn nhất, °C | float | Chưa chốt schema từ sample | 193/4276 (4.51%) | — | Kiểm tra theo thực thể; không suy NOT NULL/enum DB chỉ từ mẫu | Nội bộ theo scope | telemetry_sample (2)/telemetry_daily_snapshot_expected.json |
| telemetry_daily_snapshot_expected | charge_cycles | Số chu kỳ sạc; cần xác nhận định nghĩa equivalent cycle nguồn | int | Chưa chốt schema từ sample | 4113/4276 (96.19%) | — | Không âm; NULL nếu nguồn thiếu/không hợp lệ | Nội bộ theo scope | telemetry_sample (2)/telemetry_daily_snapshot_expected.json |
| telemetry_daily_snapshot_expected | charging_sessions | Số phiên sạc suy từ dữ liệu mẫu; chưa phải giao dịch EVSE | int | Chưa chốt schema từ sample | 0/4276 (0.0%) | — | Kiểm tra theo thực thể; không suy NOT NULL/enum DB chỉ từ mẫu | Nội bộ theo scope | telemetry_sample (2)/telemetry_daily_snapshot_expected.json |
| telemetry_daily_snapshot_expected | data_status | Trạng thái chất lượng; enum riêng theo ODO/snapshot | str | Chưa chốt schema từ sample | 0/4276 (0.0%) | MISSING, OK, PARTIAL, STALE | Kiểm tra theo thực thể; không suy NOT NULL/enum DB chỉ từ mẫu | Nội bộ theo scope | telemetry_sample (2)/telemetry_daily_snapshot_expected.json |
| telemetry_daily_snapshot_expected | distance_km | Quãng đường km; ngữ nghĩa theo trip/snapshot | float | Chưa chốt schema từ sample | 196/4276 (4.58%) | — | Không âm; NULL nếu nguồn thiếu/không hợp lệ | Nội bộ theo scope | telemetry_sample (2)/telemetry_daily_snapshot_expected.json |
| telemetry_daily_snapshot_expected | last_seen_at | Lần thấy bản tin cuối đến hết ngày báo cáo | str | Chưa chốt schema từ sample | 150/4276 (3.51%) | — | Timestamp có timezone; lưu Instant; hiển thị +07 | Nội bộ theo scope | telemetry_sample (2)/telemetry_daily_snapshot_expected.json |
| telemetry_daily_snapshot_expected | moving_minutes | Số phút chuyển động; không phải giờ máy | int | Chưa chốt schema từ sample | 0/4276 (0.0%) | — | Kiểm tra theo thực thể; không suy NOT NULL/enum DB chỉ từ mẫu | Nội bộ theo scope | telemetry_sample (2)/telemetry_daily_snapshot_expected.json |
| telemetry_daily_snapshot_expected | odo_end_km | ODO cuối ngày projection, km | float | Chưa chốt schema từ sample | 194/4276 (4.54%) | — | Kiểm tra theo thực thể; không suy NOT NULL/enum DB chỉ từ mẫu | Nội bộ theo scope | telemetry_sample (2)/telemetry_daily_snapshot_expected.json |
| telemetry_daily_snapshot_expected | organization_id | ID tổ chức pháp nhân; khác tenant_id | int | Chưa chốt schema từ sample | 0/4276 (0.0%) | — | Giữ chính xác định danh; FK logic phải đối chiếu nguồn | Nội bộ theo scope | telemetry_sample (2)/telemetry_daily_snapshot_expected.json |
| telemetry_daily_snapshot_expected | owning_tenant_path | Đường dẫn node sở hữu; lọc cây theo cấu trúc ltree | str | Chưa chốt schema từ sample | 0/4276 (0.0%) | — | Kiểm tra theo thực thể; không suy NOT NULL/enum DB chỉ từ mẫu | Nội bộ theo scope | telemetry_sample (2)/telemetry_daily_snapshot_expected.json |
| telemetry_daily_snapshot_expected | silent_hours | Số giờ từ lần gửi cuối đến cuối ngày; NULL khi chưa từng gửi | float | Chưa chốt schema từ sample | 150/4276 (3.51%) | — | Kiểm tra theo thực thể; không suy NOT NULL/enum DB chỉ từ mẫu | Nội bộ theo scope | telemetry_sample (2)/telemetry_daily_snapshot_expected.json |
| telemetry_daily_snapshot_expected | snapshot_date | Ngày snapshot UTC+7 | str | Chưa chốt schema từ sample | 0/4276 (0.0%) | — | Kiểm tra theo thực thể; không suy NOT NULL/enum DB chỉ từ mẫu | Nội bộ theo scope | telemetry_sample (2)/telemetry_daily_snapshot_expected.json |
| telemetry_daily_snapshot_expected | soc_pct_last | SOC cuối ngày nếu có lịch sử thực | float | Chưa chốt schema từ sample | 4113/4276 (96.19%) | — | 0..100 %, giữ NULL; raw phải scale trước kiểm tra | Nội bộ theo scope | telemetry_sample (2)/telemetry_daily_snapshot_expected.json |
| telemetry_daily_snapshot_expected | soh_pct_last | SOH cuối ngày; sample chỉ có ngày cuối | float | Chưa chốt schema từ sample | 4113/4276 (96.19%) | — | 0..100 %, giữ NULL; raw phải scale trước kiểm tra | Nội bộ theo scope | telemetry_sample (2)/telemetry_daily_snapshot_expected.json |
| telemetry_daily_snapshot_expected | trip_count | Số chuyến theo quy tắc ngày bắt đầu | int | Chưa chốt schema từ sample | 0/4276 (0.0%) | — | Kiểm tra theo thực thể; không suy NOT NULL/enum DB chỉ từ mẫu | Nội bộ theo scope | telemetry_sample (2)/telemetry_daily_snapshot_expected.json |
| telemetry_daily_snapshot_expected | vehicle_id | ID xe, đối chiếu biz.vehicle.id | int | Chưa chốt schema từ sample | 0/4276 (0.0%) | — | Giữ chính xác định danh; FK logic phải đối chiếu nguồn | Nội bộ theo scope | telemetry_sample (2)/telemetry_daily_snapshot_expected.json |
| telemetry_daily_snapshot_expected | vin | Số khung/định danh VIN nguồn; có giá trị legacy ngắn | str | Chưa chốt schema từ sample | 0/4276 (0.0%) | — | Kiểm tra theo thực thể; không suy NOT NULL/enum DB chỉ từ mẫu | Nội bộ theo scope | telemetry_sample (2)/telemetry_daily_snapshot_expected.json |

### telemetry_device_map

| Thực thể | Field | Ý nghĩa | Kiểu JSON quan sát | Bắt buộc schema | NULL quan sát | Enum quan sát | Kiểm tra/đơn vị | Phân loại | Nguồn |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| telemetry_device_map | device_installed | Có thiết bị theo mapping; khác đã gửi telemetry | bool | Chưa chốt schema từ sample | 0/168 (0.0%) | — | Kiểm tra theo thực thể; không suy NOT NULL/enum DB chỉ từ mẫu | Nội bộ theo scope | telemetry_sample (2)/b2b_portal_telemetry_device_map.json |
| telemetry_device_map | imei | IMEI thiết bị dạng chuỗi; không chuyển số mất 0 đầu | str | Chưa chốt schema từ sample | 4/168 (2.38%) | — | Kiểm tra theo thực thể; không suy NOT NULL/enum DB chỉ từ mẫu | Nội bộ theo scope | telemetry_sample (2)/b2b_portal_telemetry_device_map.json |
| telemetry_device_map | vehicle_id | ID xe, đối chiếu biz.vehicle.id | int | Chưa chốt schema từ sample | 0/168 (0.0%) | — | Giữ chính xác định danh; FK logic phải đối chiếu nguồn | Nội bộ theo scope | telemetry_sample (2)/b2b_portal_telemetry_device_map.json |
| telemetry_device_map | vin | Số khung/định danh VIN nguồn; có giá trị legacy ngắn | str | Chưa chốt schema từ sample | 0/168 (0.0%) | — | Kiểm tra theo thực thể; không suy NOT NULL/enum DB chỉ từ mẫu | Nội bộ theo scope | telemetry_sample (2)/b2b_portal_telemetry_device_map.json |

## 4. B — Các trường dữ liệu bổ sung được thiết kế


### common_record — ĐX

| Thực thể | Field | Kiểu logic | Bắt buộc Y/N | Định nghĩa / kiểm tra | Trạng thái |
| --- | --- | --- | --- | --- | --- |
| common_record | id | UUID/string | Y | Khóa nghiệp vụ bất biến | ĐX, dùng chung |
| common_record | organization_id | BIGINT/string | Y | Tổ chức pháp nhân | ĐX, dùng chung |
| common_record | owning_tenant_id | BIGINT/string | Y | Node quyền dữ liệu | ĐX, dùng chung |
| common_record | owning_tenant_path | ltree/string | Y | Path có lịch sử theo hiệu lực | ĐX, dùng chung |
| common_record | created_at | TIMESTAMPTZ | Y | Thời điểm tạo server | ĐX, dùng chung |
| common_record | created_by | string | Y | Actor xác thực server | ĐX, dùng chung |
| common_record | updated_at | TIMESTAMPTZ | Y | Lần sửa gần nhất | ĐX, dùng chung |
| common_record | updated_by | string | Y | Actor cập nhật | ĐX, dùng chung |
| common_record | version | BIGINT | Y | Optimistic locking; conflict trả 409 | ĐX, dùng chung |
| common_record | source_system | string | Y | Nguồn sở hữu bản ghi | ĐX, dùng chung |
| common_record | external_id | string | N | Khóa ở nguồn; unique cùng source_system khi có | ĐX, dùng chung |
| common_record | deleted_at | TIMESTAMPTZ | N | Xóa mềm; không xóa audit | ĐX, dùng chung |

### device_assignment — ĐX

| Thực thể | Field | Kiểu logic | Bắt buộc Y/N | Định nghĩa / kiểm tra | Trạng thái |
| --- | --- | --- | --- | --- | --- |
| device_assignment | device_assignment_id | UUID | Y | Khóa lịch gắn thiết bị | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| device_assignment | vehicle_id | BIGINT/string | Y | Xe được gắn | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| device_assignment | imei | string(15) | Y | Giữ dạng text; validate theo protocol | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| device_assignment | battery_serial | string | N | Pin nếu thiết bị nằm trên pin | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| device_assignment | valid_from | TIMESTAMPTZ | Y | Đầu khoảng [from,to) | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| device_assignment | valid_to | TIMESTAMPTZ | N | Cuối khoảng, NULL đang gắn | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| device_assignment | mapping_source | string | Y | Nguồn chứng minh mapping | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |

### battery_asset — ĐX

| Thực thể | Field | Kiểu logic | Bắt buộc Y/N | Định nghĩa / kiểm tra | Trạng thái |
| --- | --- | --- | --- | --- | --- |
| battery_asset | battery_id | UUID | Y | Khóa vòng đời pin | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| battery_asset | serial_number | string | Y | Serial duy nhất theo nhà sản xuất | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| battery_asset | manufacturer | string | N | Nhà sản xuất | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| battery_asset | model_code | string | Y | Model pin | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| battery_asset | chemistry | string | N | Hóa học theo nhà sản xuất | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| battery_asset | rated_capacity_kwh | decimal(12,3) | N | Năng lượng danh định kWh >0 | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| battery_asset | nominal_voltage_v | decimal(10,2) | N | Điện áp danh định V | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| battery_asset | commissioned_at | TIMESTAMPTZ | N | Ngày bắt đầu khai thác | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| battery_asset | lifecycle_status | enum | Y | IN_STOCK/INSTALLED/MAINTENANCE/RETIRED | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |

### battery_installation — ĐX

| Thực thể | Field | Kiểu logic | Bắt buộc Y/N | Định nghĩa / kiểm tra | Trạng thái |
| --- | --- | --- | --- | --- | --- |
| battery_installation | installation_id | UUID | Y | Khóa lần gắn pin | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| battery_installation | battery_id | UUID | Y | Pin được gắn | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| battery_installation | vehicle_id | BIGINT/string | Y | Xe tiếp nhận | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| battery_installation | slot_no | int | Y | Vị trí trên xe >0 | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| battery_installation | installed_at | TIMESTAMPTZ | Y | Bắt đầu gắn | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| battery_installation | removed_at | TIMESTAMPTZ | N | Kết thúc gắn; không chồng pin cùng slot | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| battery_installation | odo_at_install_km | decimal(14,3) | N | ODO khi lắp | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| battery_installation | reason | string | Y | Lý do gắn/tháo | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |

### handover — ĐX

| Thực thể | Field | Kiểu logic | Bắt buộc Y/N | Định nghĩa / kiểm tra | Trạng thái |
| --- | --- | --- | --- | --- | --- |
| handover | handover_id | UUID | Y | Biên bản giao/nhận | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| handover | assignment_id | BIGINT/string | Y | Phân công liên quan | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| handover | handover_type | enum | Y | RECEIVE/RETURN/TRANSFER | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| handover | occurred_at | TIMESTAMPTZ | Y | Thời điểm giao thực | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| handover | odo_km | decimal(14,3) | N | NULL yêu cầu lý do thiếu | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| handover | soc_pct | decimal(5,2) | N | 0..100 | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| handover | condition_note | text | N | Tình trạng tài sản | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| handover | giver_id | string | Y | Người giao | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| handover | receiver_id | string | Y | Người nhận | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| handover | inspection_id | UUID | N | Biên bản kiểm tra | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| handover | signature_ref | string | N | Tham chiếu xác nhận/đối tượng chữ ký | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |

### inspection_template — ĐX

| Thực thể | Field | Kiểu logic | Bắt buộc Y/N | Định nghĩa / kiểm tra | Trạng thái |
| --- | --- | --- | --- | --- | --- |
| inspection_template | template_id | UUID | Y | Khóa biểu mẫu | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| inspection_template | template_version | int | Y | Phiên bản bất biến sau dùng | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| inspection_template | name | string | Y | Tên mẫu | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| inspection_template | vehicle_type | string | Y | Loại xe áp dụng | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| inspection_template | items | JSON array | Y | item_id,label,type,required,fail_rule,safety_critical | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| inspection_template | active_from | TIMESTAMPTZ | Y | Hiệu lực mẫu | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |

### inspection_submission — ĐX

| Thực thể | Field | Kiểu logic | Bắt buộc Y/N | Định nghĩa / kiểm tra | Trạng thái |
| --- | --- | --- | --- | --- | --- |
| inspection_submission | inspection_id | UUID | Y | Khóa phiếu | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| inspection_submission | template_id | UUID | Y | Biểu mẫu | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| inspection_submission | template_version | int | Y | Phiên bản dùng khi nộp | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| inspection_submission | vehicle_id | BIGINT/string | Y | Xe được kiểm tra | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| inspection_submission | assignment_id | BIGINT/string | N | Phân công liên quan | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| inspection_submission | submitted_by | string | Y | Actor thực hiện | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| inspection_submission | submitted_at | TIMESTAMPTZ | Y | Thời gian nộp server | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| inspection_submission | answers | JSON array | Y | item_id,result,value,note,attachment_ids; phải đáp ứng template | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| inspection_submission | result | enum | Y | PASS/FAIL/REQUIRES_REVIEW | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| inspection_submission | client_record_id | UUID | N | Dedupe bản nháp mobile | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |

### vehicle_issue — ĐX

| Thực thể | Field | Kiểu logic | Bắt buộc Y/N | Định nghĩa / kiểm tra | Trạng thái |
| --- | --- | --- | --- | --- | --- |
| vehicle_issue | issue_id | UUID | Y | Khóa sự cố xe | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| vehicle_issue | vehicle_id | BIGINT/string | Y | Xe có sự cố | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| vehicle_issue | battery_id | UUID | N | Pin nếu liên quan | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| vehicle_issue | source_type | enum | Y | MANUAL/INSPECTION/TELEMETRY | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| vehicle_issue | source_ref | string | N | Định danh nguồn chống trùng | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| vehicle_issue | priority | enum | Y | CRITICAL/HIGH/MEDIUM/LOW; khác P1–P3 error case | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| vehicle_issue | safety_impact | enum | Y | BLOCK_OPERATION/RESTRICTED/NONE/UNKNOWN | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| vehicle_issue | description | text | Y | Mô tả sự cố | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| vehicle_issue | status | enum | Y | OPEN/TRIAGED/IN_PROGRESS/RESOLVED/CLOSED/REOPENED/CANCELLED | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| vehicle_issue | assignee_id | string | N | Người xử lý | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| vehicle_issue | resolved_at | TIMESTAMPTZ | N | Lúc giải quyết | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| vehicle_issue | resolution_note | text | N | Bắt buộc khi giải quyết/đóng | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |

### maintenance_plan — ĐX

| Thực thể | Field | Kiểu logic | Bắt buộc Y/N | Định nghĩa / kiểm tra | Trạng thái |
| --- | --- | --- | --- | --- | --- |
| maintenance_plan | plan_id | UUID | Y | Khóa kế hoạch | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| maintenance_plan | task_code | string | Y | Mã công việc | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| maintenance_plan | vehicle_id | BIGINT/string | N | Xe cụ thể hoặc gán theo model | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| maintenance_plan | model_code | string | N | Ít nhất vehicle hoặc model | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| maintenance_plan | interval_days | int | N | >0 nếu bật nhánh ngày | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| maintenance_plan | interval_km | decimal(14,3) | N | >0 nếu bật nhánh km | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| maintenance_plan | last_completed_at | TIMESTAMPTZ | N | Lần hoàn tất gần nhất | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| maintenance_plan | last_odo_km | decimal(14,3) | N | ODO mốc | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| maintenance_plan | next_due_date | date | N | Mốc ngày tính | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| maintenance_plan | next_due_odo_km | decimal(14,3) | N | Mốc km tính | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |

### work_order — ĐX

| Thực thể | Field | Kiểu logic | Bắt buộc Y/N | Định nghĩa / kiểm tra | Trạng thái |
| --- | --- | --- | --- | --- | --- |
| work_order | work_order_id | UUID | Y | Khóa WO | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| work_order | work_order_no | string | Y | Mã hiển thị duy nhất/tổ chức | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| work_order | vehicle_id | BIGINT/string | Y | Xe sửa chữa | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| work_order | issue_ids | UUID array | N | Các sự cố xử lý | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| work_order | status | enum | Y | DRAFT/APPROVED/IN_PROGRESS/COMPLETED/CLOSED/CANCELLED | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| work_order | vendor_id | UUID | N | Xưởng/nhà cung cấp | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| work_order | scheduled_at | TIMESTAMPTZ | N | Lịch hẹn | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| work_order | completed_at | TIMESTAMPTZ | N | Khi hoàn tất | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| work_order | odo_km | decimal(14,3) | N | ODO lúc sửa | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| work_order | currency | char(3) | Y | ISO currency; chưa cộng chéo tiền | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| work_order | labor_cost | decimal(18,2) | Y | >=0, tổng line công | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| work_order | parts_cost | decimal(18,2) | Y | >=0, tổng line vật tư | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| work_order | service_cost | decimal(18,2) | Y | >=0, dịch vụ khác | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| work_order | approved_by | string | N | Actor duyệt theo hạn mức | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| work_order | completion_note | text | N | Bắt buộc khi COMPLETED | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |

### work_order_line — ĐX

| Thực thể | Field | Kiểu logic | Bắt buộc Y/N | Định nghĩa / kiểm tra | Trạng thái |
| --- | --- | --- | --- | --- | --- |
| work_order_line | line_id | UUID | Y | Khóa dòng WO | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| work_order_line | work_order_id | UUID | Y | WO cha | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| work_order_line | line_type | enum | Y | LABOR/PART/SERVICE | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| work_order_line | item_id | UUID/string | N | Part/task/service nguồn | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| work_order_line | description | string | Y | Diễn giải dòng | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| work_order_line | quantity | decimal(14,3) | Y | >0 | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| work_order_line | unit | string | Y | Giờ/cái/dịch vụ | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| work_order_line | unit_price | decimal(18,2) | Y | >=0 | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| work_order_line | line_amount | decimal(18,2) | Y | quantity × unit_price theo quy tắc rounding | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| work_order_line | inventory_journal_id | UUID | N | Nếu xuất vật tư | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |

### charging_station — ĐX

| Thực thể | Field | Kiểu logic | Bắt buộc Y/N | Định nghĩa / kiểm tra | Trạng thái |
| --- | --- | --- | --- | --- | --- |
| charging_station | station_id | UUID | Y | Khóa trạm | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| charging_station | external_station_id | string | N | Mã nhà cung cấp | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| charging_station | operator_id | UUID | Y | Nhà vận hành | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| charging_station | name | string | Y | Tên trạm | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| charging_station | location | JSON | N | lat,lng,address | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| charging_station | timezone | string | Y | Múi giờ trạm | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| charging_station | connector_types | string array | N | Chuẩn đầu nối | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| charging_station | rated_power_kw | decimal(12,3) | N | Công suất danh định >0 | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |

### charging_session — ĐX

| Thực thể | Field | Kiểu logic | Bắt buộc Y/N | Định nghĩa / kiểm tra | Trạng thái |
| --- | --- | --- | --- | --- | --- |
| charging_session | session_id | UUID | Y | Khóa phiên | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| charging_session | external_session_id | string | N | Unique cùng integration/source | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| charging_session | vehicle_id | BIGINT/string | Y | Xe sạc | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| charging_session | battery_id | UUID | N | Pin nếu xác định | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| charging_session | station_id | UUID | N | NULL nếu nhập tay sạc tại nhà kèm lý do | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| charging_session | connector_id | string | N | Đầu sạc | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| charging_session | started_at | TIMESTAMPTZ | Y | Lúc bắt đầu | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| charging_session | ended_at | TIMESTAMPTZ | N | Lúc kết thúc | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| charging_session | soc_start_pct | decimal(5,2) | N | 0..100 | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| charging_session | soc_end_pct | decimal(5,2) | N | 0..100 | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| charging_session | meter_start_kwh | decimal(16,3) | N | Meter tuyệt đối đầu phiên | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| charging_session | meter_end_kwh | decimal(16,3) | N | Meter tuyệt đối cuối phiên | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| charging_session | energy_kwh | decimal(14,3) | N | Chênh meter hợp lệ, không suy từ SOC | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| charging_session | energy_source | enum | Y | EVSE_METER/INVOICE/MANUAL/ESTIMATED | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| charging_session | tariff_version | string | N | Biểu giá bất biến | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| charging_session | total_amount | decimal(18,2) | N | Tổng tiền theo chứng từ/biểu giá | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| charging_session | currency | char(3) | N | Bắt buộc nếu có tiền | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| charging_session | status | enum | Y | OPEN/COMPLETED/INCOMPLETE/RECONCILED/DISPUTED | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| charging_session | invoice_ref | string | N | Chứng từ đối soát | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |

### expense_entry — ĐX

| Thực thể | Field | Kiểu logic | Bắt buộc Y/N | Định nghĩa / kiểm tra | Trạng thái |
| --- | --- | --- | --- | --- | --- |
| expense_entry | expense_id | UUID | Y | Khóa chi phí | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| expense_entry | vehicle_id | BIGINT/string | N | Xe phân bổ; hoặc cấp tổ chức | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| expense_entry | cost_type | enum | Y | CHARGING/MAINTENANCE/INSURANCE/ACQUISITION/OTHER | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| expense_entry | posting_date | date | Y | Ngày ghi sổ | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| expense_entry | service_date | date | Y | Ngày phát sinh | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| expense_entry | amount | decimal(18,2) | Y | >=0, điều chỉnh qua entry liên kết | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| expense_entry | currency | char(3) | Y | Mã tiền tệ | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| expense_entry | tax_amount | decimal(18,2) | N | Thuế tách riêng | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| expense_entry | source_ref | string | Y | Khóa chứng từ chống trùng | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| expense_entry | source_type | enum | Y | WO/CHARGING/INVOICE/MANUAL | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| expense_entry | status | enum | Y | DRAFT/APPROVED/POSTED/REVERSED | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| expense_entry | reverses_entry_id | UUID | N | Bút toán điều chỉnh/đảo | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| expense_entry | exchange_rate_ref | string | N | Nguồn/ngày tỷ giá nếu quy đổi | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |

### warranty_claim — ĐX

| Thực thể | Field | Kiểu logic | Bắt buộc Y/N | Định nghĩa / kiểm tra | Trạng thái |
| --- | --- | --- | --- | --- | --- |
| warranty_claim | claim_id | UUID | Y | Khóa yêu cầu bảo hành | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| warranty_claim | asset_type | enum | Y | VEHICLE/BATTERY/PART | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| warranty_claim | asset_id | string | Y | Định danh tài sản | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| warranty_claim | policy_ref | string | Y | Phiên bản điều khoản | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| warranty_claim | claimed_at | TIMESTAMPTZ | Y | Ngày yêu cầu | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| warranty_claim | odo_km | decimal(14,3) | N | ODO khi yêu cầu | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| warranty_claim | status | enum | Y | DRAFT/SUBMITTED/APPROVED/REJECTED/SETTLED | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| warranty_claim | covered_amount | decimal(18,2) | N | Chi phí được bảo hành | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| warranty_claim | currency | char(3) | N | Bắt buộc khi có amount | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| warranty_claim | decision_note | text | N | Lý do duyệt/từ chối | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |

### inventory_journal — ĐX

| Thực thể | Field | Kiểu logic | Bắt buộc Y/N | Định nghĩa / kiểm tra | Trạng thái |
| --- | --- | --- | --- | --- | --- |
| inventory_journal | journal_id | UUID | Y | Khóa biến động bất biến | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| inventory_journal | part_id | UUID | Y | Mã phụ tùng | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| inventory_journal | warehouse_id | UUID | Y | Kho | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| inventory_journal | journal_type | enum | Y | RECEIPT/ISSUE/RETURN/ADJUSTMENT/TRANSFER | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| inventory_journal | quantity_delta | decimal(14,3) | Y | Có dấu theo loại chứng từ | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| inventory_journal | unit_cost | decimal(18,2) | N | Giá vốn theo policy | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| inventory_journal | currency | char(3) | N | Mã tiền tệ | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| inventory_journal | source_ref | string | Y | PO/WO/kiểm kê | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| inventory_journal | occurred_at | TIMESTAMPTZ | Y | Thời điểm phát sinh | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| inventory_journal | reason | text | N | Bắt buộc khi điều chỉnh | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |

### purchase_order — ĐX

| Thực thể | Field | Kiểu logic | Bắt buộc Y/N | Định nghĩa / kiểm tra | Trạng thái |
| --- | --- | --- | --- | --- | --- |
| purchase_order | purchase_order_id | UUID | Y | Khóa PO | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| purchase_order | vendor_id | UUID | Y | Nhà cung cấp | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| purchase_order | status | enum | Y | DRAFT/APPROVED/PART_RECEIVED/RECEIVED/CLOSED/CANCELLED | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| purchase_order | currency | char(3) | Y | Mã tiền tệ | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| purchase_order | ordered_at | TIMESTAMPTZ | N | Ngày đặt | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| purchase_order | expected_at | TIMESTAMPTZ | N | Ngày hẹn | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| purchase_order | approved_by | string | N | Người duyệt | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| purchase_order | lines | JSON array | Y | part_id,ordered_qty,received_qty,unit_price; dung sai nhận hàng cần duyệt | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |

### notification — ĐX

| Thực thể | Field | Kiểu logic | Bắt buộc Y/N | Định nghĩa / kiểm tra | Trạng thái |
| --- | --- | --- | --- | --- | --- |
| notification | notification_id | UUID | Y | Khóa thông báo | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| notification | rule_id | string | Y | Rule version | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| notification | entity_type | string | Y | Loại đối tượng | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| notification | entity_id | string | Y | Đối tượng đích | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| notification | recipient_id | string | Y | Người nhận có quyền | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| notification | channel | enum | Y | IN_APP/EMAIL/SMS/WEBHOOK; cấu hình theo giai đoạn | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| notification | dedupe_key | string | Y | Chống gửi trùng theo cửa sổ | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| notification | status | enum | Y | PENDING/SENT/FAILED/ACKNOWLEDGED | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| notification | attempt_count | int | Y | >=0 | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| notification | next_retry_at | TIMESTAMPTZ | N | Backoff retry | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |

### reservation — ĐX

| Thực thể | Field | Kiểu logic | Bắt buộc Y/N | Định nghĩa / kiểm tra | Trạng thái |
| --- | --- | --- | --- | --- | --- |
| reservation | reservation_id | UUID | Y | Khóa đặt xe | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| reservation | vehicle_id | BIGINT/string | Y | Xe đặt | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| reservation | requester_id | string | Y | Người đề nghị | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| reservation | start_at | TIMESTAMPTZ | Y | Bắt đầu dự kiến | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| reservation | end_at | TIMESTAMPTZ | Y | >start_at | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| reservation | actual_return_at | TIMESTAMPTZ | N | Lúc trả thực | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| reservation | status | enum | Y | REQUESTED/CONFIRMED/CHECKED_OUT/RETURNED/CANCELLED | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| reservation | purpose | string | Y | Mục đích sử dụng | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |

### attachment — ĐX

| Thực thể | Field | Kiểu logic | Bắt buộc Y/N | Định nghĩa / kiểm tra | Trạng thái |
| --- | --- | --- | --- | --- | --- |
| attachment | attachment_id | UUID | Y | Khóa đính kèm | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| attachment | object_key | string | Y | Khóa storage, không phải public URL | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| attachment | entity_type | string | Y | Loại bản ghi cha | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| attachment | entity_id | string | Y | Bản ghi cha | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| attachment | mime_type | string | Y | Danh sách MIME cho phép | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| attachment | size_bytes | BIGINT | Y | Cap theo policy CXN | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| attachment | sha256 | char(64) | Y | Toàn vẹn file | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| attachment | scan_status | enum | Y | PENDING/CLEAN/REJECTED | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| attachment | uploaded_by | string | Y | Actor | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |
| attachment | retention_until | TIMESTAMPTZ | N | Theo mục đích và chính sách được duyệt | ĐX, kế thừa common_record nếu là aggregate; bảng con theo khóa cha |

## 5. C — Schema báo cáo và lineage đã có

Hai phụ lục 04A và 04B sao lưu từ điển J1/J2 của project theo đúng phạm vi phiên bản nguồn. Chúng mô tả kiểu SQL, nullable, grain, khóa, lineage và công thức. Không tự coi bản J1 sau V18 là schema cuối V27. Những bổ sung mới hơn như ledger, materialized projection và contract HTTP được trình bày ở tài liệu 05 và 07. Khi triển khai đối chiếu cả migration V19–V27, không chạy lại migration cũ hoặc tạo DDL từ kiểu JSON suy luận.

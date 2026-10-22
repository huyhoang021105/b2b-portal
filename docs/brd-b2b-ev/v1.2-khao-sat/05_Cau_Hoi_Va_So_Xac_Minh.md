# Bộ câu hỏi khảo sát, sổ vấn đề và mẫu biên bản

Phiên bản 1.2 · Ngày 22/10/2026 · Giai đoạn: thu thập thông tin và phân tích sơ bộ · Chưa phê duyệt nghiệp vụ

## 1. Thứ tự khảo sát gợi ý

Trao đổi với người đặt hàng để có vấn đề, người sử dụng và người duyệt; tiếp theo gặp chủ dữ liệu và chủ IDP để đối chiếu field/role/scope; sau đó đi vào tình huống từng chủ đề. Có thể thu thập song song khi có đầu mối; không đặt deadline hoặc lịch triển khai khi chưa biết nguồn lực.

## 2. Câu hỏi phỏng vấn và bằng chứng cần thu

Các cột người trả lời/ngày/biên bản/kết luận để trống cho BA điền sau cuộc trao đổi. “Chưa thu thập” không có nghĩa đã được trả lời bằng nội dung trong code.

| ID | Đầu mối cần tìm | Câu hỏi | Bằng chứng cần nhận | Trạng thái | Người trả lời | Ngày | Biên bản | Kết luận |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| CH-FLT-01 | Quản lý/vận hành xe | Ai xem tổng quan và sẽ quyết định điều gì từ đó? | Ví dụ báo cáo đang dùng, quyết định cụ thể, tần suất và vấn đề gặp phải | Chưa thu thập |  |  |  |  |
| CH-FLT-02 | Quản lý/vận hành xe | “Tổng xe”, “xe hoạt động” và các trạng thái đang có nghĩa gì? | Quy tắc tính, trạng thái tính/không tính, mốc thời gian và ví dụ biên | Chưa thu thập |  |  |  |  |
| CH-FLT-03 | Quản lý/vận hành xe | Phân công xe/tài xế thay đổi thế nào và có lịch sử không? | Một ca/xe nhiều driver, hiệu lực, xe chưa gán, data owner | Chưa thu thập |  |  |  |  |
| CH-FLT-04 | Quản lý/vận hành xe | Biến động cần theo ngày, kỳ hay sự kiện tiếp nhận/điều chuyển? | Ví dụ chuyển nội bộ, thu hồi, xe rời phạm vi; cách cộng theo cây | Chưa thu thập |  |  |  |  |
| CH-ORG-01 | Chủ tổ chức và IDP | Organization, tenant, chi nhánh và phòng ban ánh xạ cơ cấu thực tế thế nào? | Sơ đồ tổ chức, định nghĩa node, ví dụ tên/loại đã ẩn danh | Chưa thu thập |  |  |  |  |
| CH-ORG-02 | Chủ tổ chức và IDP | Ai quản lý dữ liệu tại từng cấp, có nhiều pháp nhân/quốc gia không? | Chủ dữ liệu, quyền chéo đơn vị và scope quản trị | Chưa thu thập |  |  |  |  |
| CH-ORG-03 | Chủ tổ chức và IDP | Những nhóm người dùng nào có tài khoản; driver/technician có luôn là user không? | Nhóm danh tính và liên kết membership, trường hợp không tài khoản | Chưa thu thập |  |  |  |  |
| CH-ORG-04 | Chủ tổ chức và IDP | Cần xem trường user nào, vì mục đích gì và ai được phép thấy? | Danh mục field, mục đích theo dõi active/login và quyền xem/xuất | Chưa thu thập |  |  |  |  |
| CH-ERR-01 | Đại diện vận hành và chủ hệ thống | Error Report nói đến lỗi phần mềm, dữ liệu, thiết bị, xe hay sự cố nghiệp vụ? | Phân loại đối tượng và ví dụ lỗi thực, ranh giới báo cáo | Chưa thu thập |  |  |  |  |
| CH-ERR-02 | Đại diện vận hành và chủ hệ thống | Lỗi đến từ nguồn nào, ai sở hữu, có nguyên nhân và tác động không? | Log/schema mẫu đã mask; nguồn thời gian, mã lỗi và owner | Chưa thu thập |  |  |  |  |
| CH-ERR-03 | Đại diện vận hành và chủ hệ thống | Người dùng cần phân tích theo mức độ, đơn vị, thành phần hay khoảng thời gian nào? | Ví dụ cách ưu tiên, người quyết định và mức chi tiết | Chưa thu thập |  |  |  |  |
| CH-ERR-04 | Đại diện vận hành và chủ hệ thống | Có dùng error rate/latency không; định nghĩa tử/mẫu số và cách gộp là gì? | Công thức, loại outcome, đơn vị duration, cách xử lý thiếu log | Chưa thu thập |  |  |  |  |
| CH-ACT-01 | Người tiếp nhận và người xử lý công việc | Action List là danh sách loại việc/ca nào và phát sinh từ đâu? | Ví dụ việc thực, nguồn tạo, liên hệ Error Report/Telemetry | Chưa thu thập |  |  |  |  |
| CH-ACT-02 | Người tiếp nhận và người xử lý công việc | Ai tiếp nhận, phân công và chịu trách nhiệm; có chuyển ca/ủy quyền không? | Chức danh, quyền theo đơn vị/cá nhân, ngoại lệ mất người xử lý | Chưa thu thập |  |  |  |  |
| CH-ACT-03 | Người tiếp nhận và người xử lý công việc | Một việc đi qua những trạng thái nào, ai được đóng/mở lại? | AS-IS các bước, sự kiện kích hoạt, lý do và bằng chứng hoàn tất | Chưa thu thập |  |  |  |  |
| CH-ACT-04 | Người tiếp nhận và người xử lý công việc | Có hạn/SLA/escalation không; theo giờ thực hay giờ làm việc? | Chính sách đã ban hành nếu có; lịch/ngoại lệ, người phê duyệt | Chưa thu thập |  |  |  |  |
| CH-TEL-01 | Chủ telemetry/thiết bị và người sử dụng | Nguồn đo, thiết bị và mapping xe/pin có lịch sử hiệu lực không? | Protocol/version, thời gian đo/nhận, khóa mapping và data owner | Chưa thu thập |  |  |  |  |
| CH-TEL-02 | Chủ telemetry/thiết bị và người sử dụng | Người dùng cần dữ liệu realtime hay báo cáo lịch sử; “có báo tin” là gì? | Độ mới mong muốn, mẫu số, trạng thái missing/stale/partial và mục đích sử dụng | Chưa thu thập |  |  |  |  |
| CH-TEL-03 | Chủ telemetry/thiết bị và người sử dụng | Đơn vị/hệ số SOC, SOH, điện áp, dòng, nhiệt, ODO được xác định ở đâu? | ICD/protocol hoặc xác nhận từ người sở hữu nguồn; không chỉ generator | Chưa thu thập |  |  |  |  |
| CH-TEL-04 | Chủ telemetry/thiết bị và người sử dụng | Ngưỡng bất thường/cảnh báo do ai quyết định và dẫn đến hành động nào? | Quy tắc theo loại pin/model, chính sách phê duyệt; lịch sử đủ để tính | Chưa thu thập |  |  |  |  |
| CH-IDP-01 | Chủ IDP/bảo mật và người phê duyệt quyền | Bốn vai trò PDF có tương ứng chức danh thực không; catalog role chính thức là gì? | Role code/name/description, người chịu trách nhiệm; thay đổi so với PDF | Chưa thu thập |  |  |  |  |
| CH-IDP-02 | Chủ IDP/bảo mật và người phê duyệt quyền | Role→permission và user→role→scope được quản lý/thực thi ở đâu? | Catalog resource/action, mapping, hiệu lực, field/export policy và cơ chế scope | Chưa thu thập |  |  |  |  |
| CH-IDP-03 | Chủ IDP/bảo mật và người phê duyệt quyền | Ai đề nghị, ai duyệt, ai cấp/thu hồi; xử lý nghỉ việc/chuyển đơn vị thế nào? | AS-IS vòng đời quyền và nhật ký/biên bản hoặc ví dụ đã ẩn danh | Chưa thu thập |  |  |  |  |
| CH-IDP-04 | Chủ IDP/bảo mật và người phê duyệt quyền | Nhiều role, grant trực tiếp, DENY, quyền tạm và phiên đã đăng nhập được xử lý thế nào? | Chính sách xung đột và thu hồi có hiệu lực; ví dụ ngoài scope | Chưa thu thập |  |  |  |  |
| CH-GEN-01 | Người đặt hàng/chủ sản phẩm | Vấn đề nào cần giải quyết trước và ai chịu tác động? | Vấn đề hiện tại có ví dụ/khối lượng, tác động và người xác nhận | Chưa thu thập |  |  |  |  |
| CH-GEN-02 | Người đặt hàng/chủ sản phẩm | Mục tiêu kinh doanh và bằng chứng thành công mong muốn là gì? | Mục tiêu có thể đo; chưa cần tự đặt target hiệu năng | Chưa thu thập |  |  |  |  |
| CH-GEN-03 | Người đặt hàng/chủ sản phẩm | Ai có quyền duyệt nhu cầu, phạm vi và quyết định dữ liệu/phân quyền? | Danh sách đầu mối, cơ chế quyết định và bên liên quan | Chưa thu thập |  |  |  |  |
| CH-GEN-04 | Người đặt hàng/chủ sản phẩm | Quy mô sử dụng, dữ liệu nhạy cảm, giới hạn tiếp cận và nguồn lực hiện có là gì? | Bối cảnh hệ thống, tần suất, privacy/retention và ràng buộc thực tế | Chưa thu thập |  |  |  |  |


## 3. Sổ vấn đề/quyết định đang mở

| ID | Chủ đề | Điều cần quyết định | Câu hỏi liên quan | Trạng thái | Người quyết định | Ngày | Kết luận/biên bản |
| --- | --- | --- | --- | --- | --- | --- | --- |
| VD-01 | Mục tiêu và người duyệt | Có chủ đề dữ liệu, chưa có bài toán được đại diện nghiệp vụ xác nhận | CH-GEN-01; CH-GEN-02; CH-GEN-03 | Chưa chốt |  |  |  |
| VD-02 | Danh mục role thực tế | PDF là nguồn tham khảo theo người yêu cầu; cần xác nhận áp dụng/điều chỉnh | CH-IDP-01; CH-IDP-02 | Chưa chốt |  |  |  |
| VD-03 | Nghĩa Error Report và Action List | Không chắc chỉ là lỗi phần mềm và ca xử lý như project | CH-ERR-01; CH-ACT-01 | Chưa chốt |  |  |  |
| VD-04 | Định nghĩa Fleet/reporting và phạm vi | Nguồn khác nhau không đủ xác định KPI cần dùng | CH-FLT-02; CH-FLT-04; CH-TEL-02 | Chưa chốt |  |  |  |
| VD-05 | Ownership và mapping lịch sử | Cần xác minh owner/holder/manager, driver/user và thiết bị/pin | CH-FLT-03; CH-ORG-03; CH-TEL-01 | Chưa chốt |  |  |  |
| VD-06 | Đơn vị đo và cảnh báo | Scale generator và threshold code chưa là chính sách dữ liệu/cảnh báo thực | CH-TEL-03; CH-TEL-04 | Chưa chốt |  |  |  |
| VD-07 | Field-level và quyền xuất | PDF quyền chung chưa trả lời dữ liệu cá nhân, vị trí và export | CH-ORG-04; CH-IDP-02; CH-GEN-04 | Chưa chốt |  |  |  |
| VD-08 | Cơ chế thu hồi/xung đột quyền | Có schema/code tham khảo; chính sách thực tế chưa được ghi nhận | CH-IDP-03; CH-IDP-04 | Chưa chốt |  |  |  |


## 4. Mẫu biên bản trao đổi

Mã buổi: ____; ngày: ____; người tham gia và vai trò thực tế: ____; mục tiêu: ____; nguồn được xem: ____.

Phát biểu nghiệp vụ nguyên nghĩa: ____; ví dụ thực và ngoại lệ: ____; trường dữ liệu/role liên quan: ____; vấn đề còn khác nhau: ____; nhu cầu NC liên quan: ____; câu hỏi CH đã trả lời: ____.

Kết luận đã được người tham gia xác nhận: ____; nội dung chưa thống nhất: ____; người chịu trách nhiệm bổ sung và thời điểm đã thống nhất: ____; người kiểm tra biên bản và ngày: ____.

Không ghi “đã duyệt” nếu mới ghi chép suy luận của BA. Tách lời người tham gia, quan sát dữ liệu và khuyến nghị của BA.

## 5. Mẫu xác nhận định nghĩa trường/chỉ số

Field/chỉ số: ____; ngữ cảnh nghiệp vụ: ____; người dùng/mục đích: ____; source of truth và data owner: ____; kiểu/đơn vị: ____; null nghĩa gì: ____; giá trị hợp lệ/bắt buộc có điều kiện: ____; công thức/cửa sổ thời gian nếu có: ____; quyền xem/sửa/xuất: ____; trường hợp biên: ____; người xác nhận/ngày/biên bản: ____.

## 6. Mẫu phân quyền sau khảo sát

Role nghiệp vụ và mã thực tế: ____; người dùng/nhóm đối tượng: ____; resource: ____; action: ____; scope: ____; field/độ chi tiết/lịch sử: ____; hiệu lực: ____; điều kiện/ngoại lệ: ____; cách hợp nhất/xung đột quyền: ____; người đề nghị/duyệt/thực thi: ____; nguồn chính sách/biên bản: ____.

Mẫu này sẽ thay các ô V?/X? bằng quyết định thực tế. Không lấy ma trận tham khảo PDF làm bằng chứng quyền đã được tổ chức cấp.

# Quy trình, trạng thái, quy tắc và phân quyền

Phiên bản: 1.0 · Ngày: 22/10/2026 · Trạng thái: Dự thảo đầy đủ để thẩm định nghiệp vụ

## 1. Quy trình liên phân hệ

BP-01 Tiếp nhận và đưa xe vào khai thác (G1): Quản lý đối chiếu nguồn master → kiểm tra hồ sơ và tenant → gắn thiết bị/pin có hiệu lực → kiểm tra đủ điều kiện → điều phối giao xe → tài xế kiểm tra/nhận → ghi OPERATIONAL theo nghiệp vụ. Hồ sơ thiếu hoặc lỗi an toàn vào hàng chờ, không tự kích hoạt. Đầu ra: hồ sơ, mapping, phân công, biên bản và audit.

BP-02 Phân công và trả xe (G1): Điều phối chọn xe/tài xế/khung giờ → kiểm tra hiệu lực và xung đột trong transaction → tạo phân công → người nhận xác nhận hiện trạng/ODO/SOC → đóng phân công khi trả → xử lý hư hỏng/phí theo chính sách. Hủy trước nhận khác thu hồi sau nhận. Thay tài xế đóng khoảng cũ và mở khoảng mới; không sửa mất lịch sử.

BP-03 Telemetry đến muộn (G0): Nhận sự kiện có thời gian nghiệp vụ D và received_at D+1 → xác định xe/scope tại D → lưu bản gốc → đánh dấu phạm vi bị ảnh hưởng → rebuild đúng thứ tự có khóa writer → commit dataset/ledger → refresh projection → người dùng đọc phiên bản mới. Rebuild thất bại giữ dữ liệu đã commit trước; job log phản ánh lỗi; không giả dữ liệu mới.

BP-04 Kiểm tra đến sửa chữa (G1): Nộp form fail → issue kỹ thuật → đánh giá an toàn → đưa xe bảo dưỡng khi cần → lập/duyệt WO → xuất phụ tùng/ghi công → nghiệm thu công việc → ghi service history → xác nhận giải quyết issue → quyết định đưa xe về khai thác. Người hoàn tất công việc và người phê duyệt theo hạn mức cần được phân tách khi khách hàng yêu cầu.

BP-05 Bảo trì phòng ngừa (G1): Tính hạn ngày/km theo lần hoàn tất gần nhất → tạo reminder duy nhất cho chu kỳ → điều phối thời gian → WO → thực hiện → nghiệm thu → cập nhật mốc hoàn tất/ODO. Không reset chu kỳ khi chỉ ACK nhắc việc.

BP-06 Sạc và chi phí (G2): Webhook/nhập tay phiên sạc → dedupe → xác định xe, trạm, tariff version → đóng phiên → tính năng lượng từ meter → đối soát với nhà cung cấp → ghi chi phí approved → báo cáo chi phí/km. SOC tăng chỉ dùng kiểm tra hợp lý, không mặc định chuyển thành kWh thanh toán.

BP-07 Ca lỗi hệ thống (G0): Detector nhận occurrence → dedupe event → tạo/tăng case → tính hạn theo severity/lịch tenant → on-call nhận → xử lý → đóng với ghi chú → occurrence mới sau đóng được consumer reopen theo luật. Issue xe và error case là hai đối tượng khác nhau, có thể liên kết nhưng không dùng chung state machine.

BP-08 Điều chuyển tổ chức (G1): Duyệt đơn vị đi/đến → kiểm tra phân công đang mở → chốt thời điểm hiệu lực → đóng quyền/mapping liên quan theo policy → phát event → snapshot phản ánh scope tại ngày → đối soát added/removed hai scope và toàn cây. Xe chuyển nội bộ không tăng tổng toàn quốc.

## 2. Trạng thái và chuyển trạng thái

### 2.1. Trạng thái xe

HT có OPERATIONAL, MAINTENANCE, RETIRED. Chuyển trạng thái tác nghiệp là ĐX: OPERATIONAL→MAINTENANCE khi có bảo dưỡng/sự cố; MAINTENANCE→OPERATIONAL khi nghiệm thu đủ điều kiện; OPERATIONAL/MAINTENANCE→RETIRED khi quyết định thu hồi/ngừng. RETIRED quay lại vận hành cần quyền riêng và lý do. Lock state LOCKED/UNLOCKED/UNKNOWN độc lập status; dữ liệu khóa không phải xác nhận có API điều khiển khóa.

### 2.2. Error case hiện có

NEW/ACKNOWLEDGED/IN_PROGRESS/REOPENED là mở; RESOLVED/WONT_FIX là đóng. Lệnh người dùng không chuyển sang NEW hoặc REOPENED, không sửa case đã đóng sang trạng thái khác; reopen do xử lý occurrence. Trong nhóm mở: cho IN_PROGRESS hoặc trạng thái đóng; ACKNOWLEDGED được phép nếu trạng thái hiện tại khác IN_PROGRESS. Lệnh cùng trạng thái là hợp lệ, nhưng thay đổi assignee/note vẫn có thể là thay đổi thực. No-op và retry không thêm revision/audit. Nguồn: ErrorCaseStatus.java và action-list contract.

### 2.3. Các state machine đề xuất

Issue: OPEN→TRIAGED→IN_PROGRESS→RESOLVED→CLOSED; REOPENED từ RESOLVED/CLOSED nếu kiểm tra không đạt; CANCELLED cần lý do.

WO: DRAFT→APPROVED→IN_PROGRESS→COMPLETED→CLOSED; DRAFT/APPROVED→CANCELLED; đang làm muốn hủy phải đối soát vật tư/chi phí. COMPLETED chỉ xác nhận kỹ thuật; CLOSED xác nhận hồ sơ/chi phí theo policy.

Charging: OPEN→COMPLETED→RECONCILED; OPEN→INCOMPLETE; COMPLETED/INCOMPLETE→DISPUTED; điều chỉnh dùng adjustment liên kết, không sửa mất phiên gốc.

Import: UPLOADED→VALIDATING→READY→COMMITTING→SUCCEEDED; VALIDATING→REJECTED; COMMITTING→FAILED có báo cáo rollback/phần đã commit theo chế độ đã chọn.

## 3. Danh mục quy tắc nghiệp vụ

| Mã | Quy tắc và phạm vi | Bằng chứng / trạng thái |
| --- | --- | --- |
| BR-01 | Ngày báo cáo +07, khoảng [D 00:00,D+1 00:00); không lấy ngày UTC của timestamp làm ngày nghiệp vụ | HT decision 006 |
| BR-02 | Mẫu số Fleet gồm cả OPERATIONAL/MAINTENANCE/RETIRED có trong snapshot ngày | HT / DL |
| BR-03 | total = operational + maintenance + retired = assigned + unassigned | HT |
| BR-04 | active_rate = operational/total, null khi total 0; thang 0–1 | HT |
| BR-05 | Rollup tổ tiên bao gồm con; không cộng hai cấp | HT |
| BR-06 | unassigned_over_7d dùng >7, không dùng >=7; ngày đầu không gán là 0 | HT |
| BR-07 | added/removed là hiệu tập xe trong scope giữa D và D−1/D−7; không có mốc thì null | HT |
| BR-08 | NULL là không biết; 0 là đo/đếm được bằng không; list rỗng khác lỗi nguồn | HT |
| BR-09 | Latest telemetry chọn revision cao nhất trước lọc scope; ngoài scope không fallback bản cũ | HT |
| BR-10 | Quyền đọc và quyền ghi độc lập; actor do server xác định; kiểm tra lại khi retry | HT |
| BR-11 | Replay giữ metric nếu nguồn không đổi; build ledger vẫn có thể tăng sau commit thành công | HT, không gộp hai loại revision |
| BR-12 | Dữ liệu muộn giữ occurred_at, received_at và nguồn; không ghi đè sự kiện gốc | HT/ĐX connector |
| BR-13 | ODO lỗi/thiếu đầu/thiếu cuối không tự tính delta =0 hoặc âm | DL |
| BR-14 | Chuyến qua đêm đếm theo ngày bắt đầu; quãng đường ngày theo ODO | DL, cần chốt sản phẩm |
| BR-15 | SOH <80, nhiệt >55 là ngưỡng query hiện tại; không kết luận tiêu chuẩn an toàn của nhà sản xuất | HT; CXN theo model |
| BR-16 | Chỉ có latest battery không dựng được SOH từng ngày trước đó | DL |
| BR-17 | ID BIGINT giữ nguyên độ chính xác; các ID lớn hơn 2^53−1 phải xử lý chuỗi ở JS/Excel | DL; ĐX hợp đồng client mới |
| BR-18 | Một master DRIVER/xe tại một thời điểm theo khoảng [from,to), kiểm tra atomic | ĐX; đối soát dữ liệu UAT trước áp |
| BR-19 | Phân công tài xế không đòi hỏi user_account_id nếu nghiệp vụ dùng driver_id | DL/ĐX |
| BR-20 | VIN/plate legacy không tự chuẩn hóa làm đổi định danh; biển số có thể null | DL |
| BR-21 | Phiên sạc dùng meter kWh; không suy hóa đơn chỉ từ SOC/charging=true | ĐX |
| BR-22 | Chi phí từ một chứng từ không ghi lặp giữa WO/service/expense | ĐX |
| BR-23 | Tiền tệ khác nhau không cộng trước quy đổi theo ngày/tỷ giá nguồn được duyệt | ĐX |
| BR-24 | Snapshot lịch sử không phụ thuộc FK xe còn tồn tại ở master | HT vehicle snapshot |
| BR-25 | SLA error case P1/P2/P3 mặc định 4/24/72 giờ làm việc; lịch VN T2–T6 09–12 và 13–17, holidays hiện rỗng | HT application.yml; CXN lịch thực tế |
| BR-26 | Cache không chứa quyền; đọc lại grant/version trước dùng cache; Redis lỗi fallback DB | HT |
| BR-27 | Cursor thay scope/filter/version thì hết hiệu lực; HTTP 422 yêu cầu đọc lại | HT |
| BR-28 | Xuất file theo cùng scope, không âm thầm cắt cụt khi vượt cap | HT Action List / ĐX nghiệp vụ mới |
| BR-29 | Ghi nguồn trực tiếp ngoài adapter không tự invalidation ledger; cần quy trình controlled import | HT giới hạn |
| BR-30 | Đổi tenant path có thể làm replay lịch sử thất bại vì dim SCD1; cần temporal mapping trước triển khai điều chuyển cây | HT giới hạn; ĐX khắc phục |

## 4. Ma trận quyền mục tiêu

V=xem, T=tạo/sửa trong phạm vi, D=duyệt/đóng theo hạn mức, C=cấu hình, –=không mặc định. Tất cả là ma trận ĐX cho sản phẩm; grant thực tế do authz quyết định, không tự gán theo tên chức danh.

| Nghiệp vụ | Admin tổ chức | Quản lý xe | Điều phối | Tài xế | Bảo trì | Kế toán | On-call |
| --- | --- | --- | --- | --- | --- | --- | --- |
| Tổ chức/quyền | C | V | – | – | – | – | – |
| Hồ sơ xe | C | T/D | V | V xe giao | V | V phần chi phí | V nếu được cấp |
| Giao/nhận xe | V | D | T | Xác nhận xe giao | V | – | – |
| Telemetry/bản đồ | V | V | V | Xe giao | V | Tổng hợp cho phép | V scope vận hành |
| Kiểm tra/issue | V | D | T | T xe giao | T/D | – | – |
| WO/phụ tùng | V | D theo hạn mức | V | V trạng thái xe giao | T/D | V/đối soát | – |
| Sạc/chi phí | V | V/D | V | Nộp chứng từ xe giao | V | T/D | – |
| Báo cáo/xuất | V theo quyền | V theo scope | V theo scope | Cá nhân được duyệt | V theo scope | V tài chính | V vận hành |
| Case hệ thống | Không tự cấp | – | – | – | – | – | T + permission riêng |
| Replay/backfill | – | – | – | – | – | – | Quyền operator riêng |

Admin tổ chức không mặc định có DB credential hoặc token vận hành. Grafana đọc PostgreSQL trực tiếp: quyền API không tự bảo vệ datasource/dashboard; cần người dùng/datasource/view và kiểm thử cách ly riêng trước cung cấp đa khách hàng.

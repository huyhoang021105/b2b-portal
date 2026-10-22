# Hồ sơ khảo sát IDP, vai trò và quyền truy cập

Phiên bản 1.2 · Ngày 22/10/2026 · Giai đoạn: thu thập thông tin và phân tích sơ bộ · Chưa phê duyệt nghiệp vụ

## 1. Cơ sở lựa chọn vai trò

Theo chỉ dẫn của người yêu cầu, role và permission được tham khảo từ BRD_Tham_Khao_Fleetio_Tieng_Viet.pdf trong Downloads. Nguồn sử dụng là BRD-17 và mục 5 ma trận phân quyền mẫu. PDF tự ghi ma trận là đề xuất; tài liệu hiện tại dùng nó làm khung hỏi và phân tích, không coi là danh mục quyền đã được tổ chức phê duyệt.

Bốn tên vai trò tham khảo là Admin, Fleet Manager, Driver và Technician. Bộ ADMIN/MANAGER/OPERATOR/VIEWER của bản 1.1 không tiếp tục dùng làm giả định nền. Không tạo mã role, tài khoản demo hoặc grant khi biên soạn hồ sơ khảo sát.

## 2. Danh mục vai trò tham khảo

| ID tham chiếu BA | Vai trò | Trách nhiệm gợi ý | Nguồn | Tình trạng |
| --- | --- | --- | --- | --- |
| ROLE-TK-01 | Admin | Quản trị người dùng, vai trò và quyền; cấu hình phạm vi tổ chức | PDF BRD-17 và mục 5 | Tên/nhóm trách nhiệm tham khảo; chưa có mã role chính thức |
| ROLE-TK-02 | Fleet Manager | Theo dõi đội xe và sử dụng thông tin để quản lý trong đơn vị phụ trách | PDF mục 2 và mục 5 | Cần xác nhận quyền xem dữ liệu kỹ thuật/người dùng của đơn vị |
| ROLE-TK-03 | Driver | Người vận hành xe; có thể cần xem thông tin liên quan xe hoặc công việc được giao | PDF mục 2 và mục 5 | Chưa xác nhận có tài khoản portal; driver trong dữ liệu không đồng nhất user |
| ROLE-TK-04 | Technician | Người kỹ thuật; có thể cần xem thông số hoặc xử lý vấn đề thuộc trách nhiệm | PDF mục 2 và mục 5 | Không suy mọi Technician được ghi mọi ca lỗi hệ thống |


ID ROLE-TK chỉ phục vụ truy vết tài liệu, không phải role_code của hệ thống. Vai trò nghiệp vụ có thể ánh xạ nhiều role kỹ thuật, hoặc ngược lại; cần catalog thực tế để xác định. Một người có thể mang nhiều vai trò, nhưng điều đó và cách hợp nhất quyền vẫn phải hỏi.

## 3. Ma trận gốc trong PDF để đối chiếu

Ký hiệu theo PDF: X=thực hiện, V=xem, –=không cấp. Toàn bộ bảng dưới đây là ma trận mẫu của tài liệu tham khảo.

| Nghiệp vụ PDF | Admin | Fleet Manager | Driver | Technician |
| --- | --- | --- | --- | --- |
| Hồ sơ xe | X | X | V | V |
| Kiểm tra | X | X | X | V |
| Issue | X | X | X | X |
| Work Order | X | X | V | X |
| Báo cáo chi phí | X | X | – | – |
| Quản lý quyền | X | – | – | – |


Kiểm tra, Work Order và báo cáo chi phí trong bảng chỉ được giữ để hiểu cách PDF phân tách vai trò. Chúng không trở thành phạm vi chức năng dự án mới. Quyền “Hồ sơ xe” không tự bằng quyền tổng hợp toàn đội; Issue không tự bằng error case phần mềm; quản lý người dùng không tự bằng xem mọi dữ liệu cá nhân.

## 4. Khung quyền cần làm rõ cho sáu chủ đề

| ID BA | Đối tượng | Hành động cần khảo sát | Phạm vi cần làm rõ | Nguồn/mức độ | Câu hỏi trọng tâm |
| --- | --- | --- | --- | --- | --- |
| PER-TK-01 | Fleet Overview | Xem tổng quan/danh sách xe | Tổ chức, chi nhánh hoặc xe được liên hệ | PDF mục 5 quyền hồ sơ xe; TK áp dụng cho báo cáo | Ai được xem tổng toàn đội và từng xe? |
| PER-TK-02 | Organization/User | Xem thông tin tổ chức/người dùng | Đơn vị phụ trách; mức chi tiết cá nhân | PDF BRD-17; TK phạm vi cụ thể | Có được xem tên/email/trạng thái của user khác không? |
| PER-TK-03 | Error Report | Xem thống kê và chi tiết lỗi | Loại lỗi và đơn vị chịu trách nhiệm | TK: PDF không mô tả Error Report dự án này | Lỗi hệ thống hay xe, ai cần biết chi tiết? |
| PER-TK-04 | Action List | Xem, nhận, phân công hoặc cập nhật công việc/ca | Đối tượng được giao hoặc trong đơn vị | TK, không đồng nhất Issue/WO với case phần mềm | Có những hành động nào và ai có quyền đóng/chuyển người xử lý? |
| PER-TK-05 | Telemetry | Xem thông số tổng hợp/chi tiết/vị trí | Xe/đơn vị; loại field và lịch sử | TK theo nguyên tắc scope PDF BRD-17 | Driver có được thấy lịch sử/GPS ngoài ca? Technician thấy xe nào? |
| PER-TK-06 | IDP | Xem/cấp/sửa/thu hồi quyền | Tổ chức hoặc phạm vi ủy quyền quản trị | PDF mục 5: Admin được quản lý quyền; TK áp dụng | Ai duyệt, ai thực hiện và có giới hạn tự cấp quyền không? |
| PER-TK-07 | Liên phân hệ | Xuất dữ liệu | Cùng scope và mức chi tiết được phê duyệt | TK, quyền xuất cần hỏi riêng | Có quyền xuất độc lập với xem không? Cần che field nào? |


Các ID PER-TK là mục khảo sát, không phải API permission_code. “Xem, tạo, sửa, xóa, phân công, đóng, xuất, cấp/thu hồi” là danh sách hành động cần đối chiếu theo đối tượng, không là cam kết tất cả phải triển khai.

### 4.1. Ma trận làm việc để trao đổi stakeholder

V?/X? là giả thuyết nên thảo luận, không phải quyền đã cấp. “Chưa rõ” không có nghĩa cho phép hay từ chối. Các phạm vi xe được giao/xe phụ trách/đơn vị là hướng cần xác nhận, không phải policy đang chạy.

| Đối tượng/hành động | Admin | Fleet Manager | Driver | Technician | Tình trạng |
| --- | --- | --- | --- | --- | --- |
| Fleet Overview — xem | V? | V? | V? xe được giao | V? xe phụ trách | Chờ khảo sát; không tương đương quyền hồ sơ xe |
| Organization/User — xem | V? | V? đơn vị phụ trách | Chưa rõ | Chưa rõ | Chờ xác nhận mức chi tiết và dữ liệu cá nhân |
| Error Report — xem | V? | V? nếu có trách nhiệm | Chưa rõ | V? nếu là lỗi kỹ thuật liên quan | Cần chốt nghĩa “Error” trước |
| Action List — xem/cập nhật | X? | X? theo trách nhiệm | Chưa rõ | X? việc được giao | Chưa xác nhận workflow, loại case và phê duyệt |
| Telemetry — xem | V? | V? theo đơn vị | V? xe được giao | V? xe phụ trách | Mỗi nhóm field/lịch sử/GPS có thể khác quyền |
| IDP — quản lý quyền | X? | Chưa cấp trong mẫu PDF | Chưa cấp trong mẫu PDF | Chưa cấp trong mẫu PDF | Mẫu PDF dành Admin; chính sách dự án còn chờ xác nhận |
| Xuất dữ liệu | Chưa rõ | Chưa rõ | Chưa rõ | Chưa rõ | Không suy quyền xuất từ quyền xem |


Không nạp bảng này vào IDP. Sau phỏng vấn, mỗi ô được cập nhật thành quyết định có điều kiện, scope, field được thấy, người duyệt và biên bản. Quyền xem dữ liệu tổng hợp, chi tiết, lịch sử, vị trí và xuất file có thể cần tách; chưa biết thì giữ mở.

## 5. Những gì quan sát được trong project

| ID | Quan sát | Nguồn | Giới hạn |
| --- | --- | --- | --- |
| IDP-QS-01 | Có user_account, organization, tenant, membership, app_role, permission, user_role_assignment, user_permission_grant trong DDL | V1 schema | QS: cấu trúc project; không là role catalog của khách hàng |
| IDP-QS-02 | Scope mode trong schema gồm SELF_ONLY/SELF_AND_CHILDREN/GLOBAL | V1 user_role_assignment | QS: enum tham khảo; ý nghĩa tổ chức và người được cấp cần xác nhận |
| IDP-QS-03 | Adapter đọc report lấy scope từ role assignment còn hiệu lực | PostgresScopeGrantReader | QS: hành vi project; chưa chứng minh hệ thống IDP khách hàng kiểm quyền theo cách này |
| IDP-QS-04 | Direct permission grant có ALLOW/DENY; checker write ưu tiên DENY trong country/scope | PostgresPermissionGrantReader; PermissionChecker | QS: một cơ chế cụ thể, không gán thành chính sách toàn hệ thống mới |
| IDP-QS-05 | Permission report:error-case:write xuất hiện trong checker | PermissionChecker.java | QS: mã tham khảo sẵn có, không phải tên permission bắt buộc cho dự án mới |
| IDP-QS-06 | keycloak_sub/keycloak_realm có trong user_account | V1 schema | QS: liên kết định danh trong DDL; chưa xác nhận provider/SSO hoặc cách đăng nhập thực tế |


IDP cần được khảo sát riêng hai phần: nhận diện danh tính và quyết định/thực thi quyền. Chưa rõ policy nằm ở IDP, dịch vụ phân quyền hay từng ứng dụng. Không mặc định token map demo, direct grant của project hoặc framework cụ thể là giải pháp của dự án mới.

## 6. Vòng đời quyền cần thu thập — chưa phải AS-IS đã xác minh

Thu thập các bước thực tế khi tạo danh tính, tham gia tổ chức, đề nghị quyền, phê duyệt, thực thi, đổi vị trí/đơn vị, cấp quyền tạm thời, khóa/thu hồi và rà soát định kỳ. Với từng bước hỏi ai yêu cầu, ai duyệt, ai ghi vào hệ thống, mất bao lâu và lưu bằng chứng gì. Chưa có thông tin để vẽ quy trình hiện tại chính thức.

Các tình huống khai thác: một người thuộc hai đơn vị; vai trò chồng lấn; xe điều chuyển tenant; tài xế không có user; kỹ thuật viên ngoài doanh nghiệp; Admin theo một tổ chức hay toàn hệ thống; quyền hết hạn; người nghỉ việc nhưng phiên đăng nhập còn; quyền xem được nhưng không được xuất. Đây là câu hỏi chính sách, chưa phải test case đã có expected.

## 7. Thông tin cần xin từ đầu mối IDP

Catalog role code/name/description; catalog permission và resource/action; mapping role→permission; user→role→organization/scope có thời hạn; đặc quyền và ủy quyền; quy tắc xung đột/ALLOW/DENY; field-level/export policy; điều kiện account/membership active; vòng đời đăng nhập/thu hồi; nhật ký và người phê duyệt. Đề nghị cung cấp metadata hoặc bản đã ẩn danh; không cần token hoặc mật khẩu.

Khi chưa có catalog chính thức, giữ role PDF ở nhãn TK và các quan sát schema/code ở nhãn QS. Không tự nâng hai loại nguồn thành xác nhận nghiệp vụ của khách hàng.

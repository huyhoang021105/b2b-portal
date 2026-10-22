# IDP tối giản, role, permission và quy tắc nghiệp vụ

Phiên bản 1.1 · Ngày 22/10/2026 · Phạm vi đồ án sinh viên · Dự thảo

## 1. Phần tham khảo Fleetio và cách áp dụng

PDF BRD_Tham_Khao_Fleetio_Tieng_Viet.pdf, BRD-17 “Người dùng, vai trò & bảo mật”, nêu User/Role/Permission, cấu hình tổ chức, quyền tối thiểu và giới hạn phạm vi. Mục 5 có ma trận Admin/Fleet manager/Driver/Technician và nhấn mạnh đó là đề xuất. Bộ BRD đồ án áp dụng cấu trúc user→role→hành động→scope; không sao chép các quyền kiểm tra/bảo trì/chi phí vì đã ngoài phạm vi.

ADMIN gần Admin; MANAGER gần Fleet manager. OPERATOR và VIEWER là vai trò đề xuất riêng cho báo cáo/xử lý lỗi của đồ án; không khẳng định Fleetio có hai role này. Không đưa Driver/Technician vào MVP vì không làm tác nghiệp tài xế/xưởng. PDF là tài liệu tham khảo công khai, không mô tả dữ liệu hay cơ chế IDP thực tế của project.

## 2. Chức năng IDP phải hoàn thành

Dùng danh tính demo hiện có hoặc synthetic; token cá nhân ánh xạ server sang user_account_id. Tạo danh mục bốn role; gán role, scope và thời hạn bằng script/fixture. Cấp/thu hồi grant ghi ca lỗi bằng công cụ quản trị có kiểm soát, có bản ghi actor/thời điểm/lý do trong audit nếu công cụ hỗ trợ hoặc nhật ký quản trị demo kèm before/after và ID thay đổi. Chứng minh quyền có hiệu lực qua request thực tế. Không làm CRUD user, thiết kế role tùy biến hay màn quản trị IDP trong MVP.

Không lưu mật khẩu/token thật trong BRD/CSV. Khi cần đăng nhập để trình diễn, dùng API client chọn profile credential cá nhân đã cấu hình; không gọi đó là hoàn thành giao thức SSO. Nếu xây frontend riêng sau này mới xác định login/session tương ứng.

## 3. Bốn vai trò đề xuất

| Role code | Nhiệm vụ | Scope mẫu | Ghi Action List | Quản trị IDP |
| --- | --- | --- | --- | --- |
| ADMIN | Quản trị bộ dữ liệu demo; xem 5 nhóm báo cáo | GLOBAL hoặc phạm vi demo được giao | Chỉ ghi case nếu có ALLOW write riêng | Chuẩn bị/cấp/thu hồi bằng script/fixture có kiểm soát |
| MANAGER | Xem Fleet, Org/User, Error Report, Action List, Telemetry | SELF_AND_CHILDREN tại node quản lý | Không mặc định | Không |
| OPERATOR | Xem 5 nhóm báo cáo và xử lý case khi được cấp quyền | SELF_ONLY hoặc SELF_AND_CHILDREN tại đơn vị | Có khi ALLOW write phủ tenant thật và không DENY | Không |
| VIEWER | Xem 5 nhóm báo cáo và CSV Action List theo scope | SELF_ONLY hoặc SELF_AND_CHILDREN được cấp | Không | Không |


Tên role chỉ là nhóm nghiệp vụ. Adapter hiện tại xem mọi role assignment còn hiệu lực như grant đọc scope. Vì vậy tất cả bốn role đều được đọc năm nhóm báo cáo trong scope; sự khác nhau chính là phạm vi và grant ghi ca lỗi. Không mô tả VIEWER bị chặn Error Report nếu backend chưa có kiểm tra read permission tương ứng.

## 4. Danh mục quyền tối thiểu

| Quyền/khái niệm | Tác dụng | Cơ chế | Điều kiện |
| --- | --- | --- | --- |
| READ_SCOPE | Quyền đọc chung 5 nhóm báo cáo | HT: user_role_assignment + scope_mode, không phải permission_code mới | Mọi role active có scope hợp lệ đều đọc được; không tạo ma trận read riêng từng module |
| report:error-case:write | Cập nhật status/assignee/note case | HT: authz.permission/user_permission_grant và PermissionChecker | Cần cả read scope và ALLOW write; DENY ưu tiên; tên role không tự cấp quyền |
| ADMIN_DEMO | Thực hiện quy trình quản trị fixture | ĐX: quy trình/script của người vận hành demo, không phải API permission mới | Không công khai qua browser; không mặc định cấp DB credential cho user ADMIN |


### 4.1. Ma trận thao tác

| Chức năng | ADMIN | MANAGER | OPERATOR | VIEWER |
| --- | --- | --- | --- | --- |
| Fleet Overview và danh sách xe | Xem theo scope | Xem theo scope | Xem theo scope | Xem theo scope |
| Organization/User | Xem khi scope phủ root org/user tương ứng | Như ADMIN trong scope | Như ADMIN trong scope | Như ADMIN trong scope |
| Error Report | Xem theo scope | Xem theo scope | Xem theo scope | Xem theo scope |
| Telemetry | Xem theo scope | Xem theo scope | Xem theo scope | Xem theo scope |
| Action List/CSV | Xem/xuất theo scope | Xem/xuất theo scope | Xem/xuất theo scope | Xem/xuất theo scope |
| PATCH Action List | Chỉ khi có grant write | Không mặc định | Có grant write mới thực hiện | Không |
| Cấu hình role/grant demo | Theo quy trình quản trị, không là endpoint công khai | Không | Không | Không |

### 4.2. Quy tắc hiệu lực và thu hồi

Read grant dùng active=true, revoked_at null, effective_from<=now và effective_until null hoặc >now. Khoảng kết thúc là loại trừ. Write grant hiện tại dùng active/revoked_at, country và scope_tenant_path; không có trường effective_until trong bảng user_permission_grant. Khi quyền role hết hạn, read scope không hợp lệ thì PATCH cũng bị chặn dù write grant còn; vẫn cần thu hồi grant ghi không còn dùng để giữ cấu hình rõ ràng.

Thu hồi role phải cập nhật active/revoked_at/revoked_by nhất quán ràng buộc DB. Thu hồi write phải cập nhật active/revoked_at; không xóa lịch sử. Đổi role OPERATOR→VIEWER không tự thu hồi direct grant trong mã hiện tại: quy trình quản trị demo phải thu hồi write không còn phù hợp và kiểm tra lại. Nếu user còn role khác đủ điều kiện, đối chiếu toàn bộ assignment/grant trước quyết định, không xóa nhầm quyền từ nguồn khác.

Read scope phải hợp lệ và permission write phải phủ tenant thật của case. SELF_ONLY không ghi case con dù direct write grant phủ subtree. DENY write thắng ALLOW trong cùng country/scope; đây không phải DENY cho mọi thao tác đọc. Không tự mở rộng cơ chế hiện có thành một policy engine phức tạp.

Khóa tài khoản ở identity.user_account.active chưa được ReportCallerFilter kiểm tra trực tiếp. Do đó không cam kết active=false tự chặn bearer. MVP demo thu hồi quyền bằng revoke assignment/grant; khi cần vô hiệu hoàn toàn credential, bỏ token khỏi cấu hình server và nạp lại cấu hình theo cách app hỗ trợ. Kiểm tra trạng thái account ở filter là hướng mở rộng, chưa là yêu cầu mới.

## 5. Bộ dữ liệu IDP demo nhỏ

Dùng cây đã có trong DB; có thể chọn vn.xanh_ha_noi và hai nhánh con từ seed V13/V15. Không tự trộn path này với vn.fefefe trong UAT nếu chưa có mapping. User demo có ID synthetic, không dùng tên/email của tài xế UAT.

| Tài khoản ký hiệu | Role | Scope / quyền cần chứng minh |
| --- | --- | --- |
| demo_admin | ADMIN | GLOBAL trên root vn; chỉ dùng bộ demo; grant ghi nếu bài demo cần |
| demo_manager | MANAGER | SELF_AND_CHILDREN trên một node có nhánh con |
| demo_operator | OPERATOR | SELF_AND_CHILDREN tại nhánh A; ALLOW report:error-case:write cùng nhánh |
| demo_viewer | VIEWER | Cùng nhánh A, không grant write; kết quả đọc dùng để so với operator |
| demo_self | VIEWER | SELF_ONLY tại node có cả xe trực tiếp và xe con; chứng minh không lộ con |

Đây là danh sách fixture cần chuẩn bị, không phải account đã tạo bởi việc viết BRD. Seed user_account phải đáp ứng DDL hiện có: username lower-case, keycloak_sub/realm placeholder synthetic duy nhất, email synthetic hoặc phone giả hợp lệ theo schema; không tạo credential IdP thật. Seed organization/tenant trước membership/role assignment. permission_code write phải có trước direct grant. Không gán GLOBAL cho mọi user để “demo cho chạy”.

## 6. Luồng quản trị tối thiểu

IDP-F01 Cấp quyền: quản trị viên chọn user/role/scope → kiểm tra tham chiếu → ghi assignment hiệu lực → cấp direct write nếu user được xử lý lỗi → lưu nhật ký trước/sau → dùng token của user gọi read/PATCH để kiểm chứng.

IDP-F02 Thu hồi: chọn assignment/grant đúng ID → ghi actor/thời gian/lý do → revoke nhất quán → gọi lại read hoặc PATCH → kiểm tra 403 theo quyền còn lại. Không lấy việc ẩn nút UI làm bằng chứng thu hồi.

IDP-F03 Thử DENY: user có read scope và write ALLOW → thêm write DENY vào nhánh A → PATCH nhánh A bị 403 → xóa hiệu lực DENY bằng revoke trên bộ test → kiểm tra kết quả quyền phục hồi theo grant còn lại. DENY không làm mất read grant.

## 7. Quy tắc dùng chung sáu phân hệ

| Mã | Quy tắc bắt buộc |
| --- | --- |
| BR-01 | Ngày D là +07, [D 00:00,D+1 00:00). Request report nhận Instant có timezone |
| BR-02 | NULL khác 0; lỗi DB khác không có bản ghi; không lấp dữ liệu thiếu bằng số 0 |
| BR-03 | Fleet total gồm 3 status và bằng assigned+unassigned; không cộng cha với con |
| BR-04 | active_rate và telemetry daily reporting_rate dùng 0–1; Error Report error_rate_pct dùng 0–100 |
| BR-05 | unassigned_over_7d đếm >7; added/removed thiếu mốc thì null |
| BR-06 | ID BIGINT có thể vượt 2^53−1; giữ nguyên khi đọc bằng JS/Excel, không đổi API number sang string âm thầm |
| BR-07 | Org Overview là tổng org; chỉ caller phủ root org được thấy, không trả tổng org cho user chỉ có nhánh |
| BR-08 | Telemetry latest ngoài scope không fallback revision cũ; MISSING/silent/reporting có định nghĩa riêng |
| BR-09 | Query filter không mở quyền; server xác định caller, actor và scope; CSV cùng chính sách đọc |
| BR-10 | Case severity P1/P2/P3; status NEW/ACKNOWLEDGED/IN_PROGRESS/RESOLVED/WONT_FIX/REOPENED |
| BR-11 | Trong case mở: cho IN_PROGRESS hoặc trạng thái đóng; ACKNOWLEDGED khi hiện tại khác IN_PROGRESS; giữ cùng status là hợp lệ |
| BR-12 | Không PATCH sang NEW/REOPENED; case đóng không cho đổi trạng thái bằng PATCH; reopen do consumer occurrence |
| BR-13 | Idempotency-Key UUID; retry không tăng audit do cùng lệnh; reuse key khác body trả 409 |
| BR-14 | data_as_of là watermark dữ liệu; generated_at là lúc tạo response; revision xe khác dataset revision |
| BR-15 | Correction/rebuild chạy trên DB test; không yêu cầu màn job hoặc hệ thống alert tự động mới |

Lưu ý SLA hiện có P1/P2/P3 dùng giờ làm việc 4/24/72 theo lịch VN cấu hình. MVP chỉ hiển thị due_at và sử dụng logic sẵn có; không xây lịch nghỉ lễ/SLA designer mới.

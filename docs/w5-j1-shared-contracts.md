# Contract J1 dùng chung với J2 (tuần 5)

## 1. PermissionChecker cho PATCH Action List

Port: `access.application.usecase.PermissionChecker.require(userAccountId, permissionCode, scope)`.

- Mã quyền: `PermissionChecker.ERROR_CASE_WRITE = "report:error-case:write"`. Đây là quyền ghi riêng: read token và scope grant đọc (`authz.user_role_assignment`) không bao giờ thành quyền ghi.
- Nguồn: `authz.user_permission_grant` còn hiệu lực (`active AND revoked_at IS NULL`) và cùng `country_code` với nhãn gốc của scope case (grant ghi ở nước khác không tính, kể cả DENY). Một ALLOW phủ node và cây con theo từng nhãn (`vn.ha_noi` không phủ `vn.ha_noi_2`). DENY phủ scope thì thắng mọi ALLOW.
- Kết quả: không đủ quyền hoặc scope `null` (case chưa gắn tenant) → `PermissionDeniedException`, `AccessExceptionHandler` trả `403` với message chung `missing write permission` (không nêu tenant của case hay mã quyền). Mã quyền sai định dạng → `IllegalArgumentException` (lỗi lập trình, không phải 403).

Thứ tự trong writer J2 (một transaction):

1. `SELECT … FROM ops.error_case WHERE id = ? FOR UPDATE`.
2. Không có dòng → `404`, không gọi checker.
3. `permissionChecker.require(caller, ERROR_CASE_WRITE, ScopePath.parse(case.tenant_path))` trong cùng transaction: `PostgresPermissionGrantReader` dùng `JdbcTemplate` nên chạy trên connection của transaction đang mở.
4. Ghi status/audit/command như hiện tại.

Grant bị thu hồi và commit trước bước 3 thì bước 3 thấy và trả 403. Thu hồi commit sau bước 3 không chặn lệnh ghi đang chạy (READ COMMITTED, không khóa dòng grant).

Chưa làm: quyền suy ra từ role (`authz.casbin_rule`). Mã quyền phải có trong `authz.permission` ở môi trường thật; repo không seed mã này.

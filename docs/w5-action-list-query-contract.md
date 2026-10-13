# Action List — query contract

Nền query/fixture cho GET `/action-list` và CSV; chưa có HTTP endpoint, opaque cursor codec, metadata hay PATCH.
Đọc trạng thái hiện tại từ `ops.error_case`, tái sử dụng domain/row mapper lifecycle; không có migration mới.

- Caller phải xác thực và resolve grants qua `ReportAccessService`. Scope bắt buộc: SELF_ONLY dùng `=`, subtree/GLOBAL dùng `<@` node đã chọn. Tenant NULL không hiện trong report scoped.
- Status mặc định gồm NEW, ACKNOWLEDGED, IN_PROGRESS, REOPENED. Truyền tập status cụ thể để đọc ca đóng hoặc mọi trạng thái; tập rỗng không hợp lệ. Severity/assignee/component là filter chính xác, null nghĩa không lọc; chuỗi trống không hợp lệ.
- Sort whitelist: LAST_SEEN_DESC (mặc định, timestamp DESC/id ASC), DUE_AT (ASC NULLS LAST/id ASC), CASE_ID (ASC). ID là VARCHAR, không chuyển sang long. Timestamp giữ precision PostgreSQL, không cắt xuống giây.
- SQL áp scope và mọi filter trước keyset/LIMIT. Page size 1–200; lấy thêm một dòng để biết có trang kế tiếp, không dùng OFFSET. `next` là vị trí nội bộ có kiểu, null ở trang cuối; DUE_AT xử lý cả chuyển sang NULL và phân trang giữa các NULL.
- Không có input tên cột SQL; sort enum và predicate là hằng số, các giá trị được bind. Query timeout được đổi thành QueryTimeoutException để HTTP handler sau này trả 503.
- Keyset được kiểm chứng không trùng/bỏ dòng trên dataset cố định. Case có thể đổi status/assignee/last_seen_at giữa các request; chưa cam kết snapshot xuyên trang. Opaque cursor ở HTTP task phải bind sort/filter/scope/policy và dataset version để phát hiện context đổi.

Fixture chỉ chạy trong PostgreSQL test riêng, gồm ba mode scope, root khác/tenant gần tên/tenant NULL, ca đóng/reopen, assignee/deadline NULL và timestamp trùng có microsecond.
Chưa dùng job-run metadata thay cho version Action List; `data_as_of`, CSV cap/escaping và PATCH PermissionChecker sẽ tích hợp ở task tiếp theo khi port dùng chung sẵn sàng.

CSV renderer: 16 cột domain theo header cố định, UTF-8 không BOM, CRLF, quote mọi ô, nhân đôi dấu quote, NULL thành ô rỗng; tối đa 10.000 dòng. Chỉ nhận dữ liệu đã được caller phân quyền, không tự query hoặc đăng ký HTTP export.
Ô có nguy cơ formula (kể cả whitespace/full-width/control prefix) được thêm TAB trong quoted field theo [OWASP](https://community.owasp.org/attacks/CSV_Injection); TAB là một phần dữ liệu xuất, cần giữ khi đọc lại. Chưa kiểm chứng hành vi mọi spreadsheet hoặc sau khi người dùng lưu lại file; snapshot/version, cap query/thời gian và manifest thuộc adapter export sau này.

# Action List — query contract

HTTP GET `/action-list` và `GET /action-list/export.csv` dùng chung query/fixture và bộ filter. PATCH chưa đăng ký, chờ port quyền ghi dùng chung.
Đọc trạng thái hiện tại từ `ops.error_case`, tái sử dụng domain/row mapper lifecycle; không có migration mới.

- Caller phải xác thực và resolve grants qua `ReportAccessService`. Scope bắt buộc: SELF_ONLY dùng `=`, subtree/GLOBAL dùng `<@` node đã chọn. Tenant NULL không hiện trong report scoped.
- Status mặc định gồm NEW, ACKNOWLEDGED, IN_PROGRESS, REOPENED. Truyền tập status cụ thể để đọc ca đóng hoặc mọi trạng thái; tập rỗng không hợp lệ. Severity/assignee/component là filter chính xác, null nghĩa không lọc; chuỗi trống không hợp lệ.
- Sort whitelist: LAST_SEEN_DESC (mặc định, timestamp DESC/id ASC), DUE_AT (ASC NULLS LAST/id ASC), CASE_ID (ASC). ID là VARCHAR, không chuyển sang long. Timestamp giữ precision PostgreSQL, không cắt xuống giây.
- SQL áp scope và mọi filter trước keyset/LIMIT. Page size 1–200; lấy thêm một dòng để biết có trang kế tiếp, không dùng OFFSET. `next` là vị trí nội bộ có kiểu, null ở trang cuối; DUE_AT xử lý cả chuyển sang NULL và phân trang giữa các NULL.
- Không có input tên cột SQL; sort enum và predicate là hằng số, các giá trị được bind. Query timeout được đổi thành QueryTimeoutException để HTTP handler sau này trả 503.
- Keyset được kiểm chứng không trùng/bỏ dòng trên dataset cố định. Mỗi HTTP page đọc grants và case trong cùng snapshot; case có thể đổi status/assignee/last_seen_at giữa các request, chưa cam kết snapshot xuyên trang. Cursor bind sort/filter/scope/policy; dataset version chưa có và phải bổ sung khi ledger dùng chung sẵn sàng.

Fixture chỉ chạy trong PostgreSQL test riêng, gồm ba mode scope, root khác/tenant gần tên/tenant NULL, ca đóng/reopen, assignee/deadline NULL và timestamp trùng có microsecond.
Không dùng job-run metadata thay cho version Action List; `data_as_of` theo committed dataset version và PATCH PermissionChecker cần port dùng chung của J1.

## HTTP list

- `GET /action-list` với bearer từ `REPORT_API_TOKENS`; bắt buộc `scope_path`, GLOBAL cũng phải chọn một node. Caller/mode chỉ lấy phía server. Token thiếu/sai → 401, thiếu grant/vượt scope → 403.
- Optional `status` comma-separated hoặc lặp tham số, `severity`, `assignee`, `component`, `sort`; dùng cùng parser/canonical `ActionListFilters` với CSV. Enum case-sensitive; status có thể đổi thứ tự hoặc lặp mà không đổi cursor context. Sort mặc định LAST_SEEN_DESC.
- `page_size` 1–200, mặc định 50; `cursor` opaque Base64URL JSON tối đa 2048 ký tự, schema version 1. Cursor giữ VARCHAR ID và timestamp UTC đến microsecond; DUE_AT chấp nhận value null. Payload malformed, field lạ/duplicate, version lạ, sort/value/ID sai hoặc context đổi → 422. Đổi page size được phép.
- Fingerprint SHA-256 trên JSON context có kiểu/canonical: requested scope, include-descendants, status set, severity, assignee, component và sort. Không join filter bằng delimiter có thể nhập từ client; null khác chuỗi `"null"`. Fingerprint không phải chữ ký: client có thể đổi vị trí trong query được phép; server luôn resolve quyền và bound SQL lại.
- Response `{data:[...],meta:{...}}`; rows dùng `ErrorCaseResponse` giống API đọc cũ, giữ NULL và precision. `meta.next_cursor=null` ở trang cuối, kết quả rỗng trả `data:[]`. HTTP 200 `Cache-Control: no-store`.
- Meta gồm `data_as_of`, `generated_at`, `revision`, `next_cursor`, `read_transaction_started_at`, `dataset_version`. `data_as_of/revision/dataset_version` để null vì chưa có ledger cho trạng thái hiện tại/occurrence/PATCH/reopen. Read timestamp là PostgreSQL transaction timestamp thật, không phải committed watermark; generated_at chỉ là thời điểm tạo response.
- Mỗi request dùng transaction mới read-only/REPEATABLE READ, cùng datasource cho đọc grants và case. Thay case/grant sau khi pin snapshot không trộn page đang đọc; request sau resolve quyền lại. Cursor **chưa phát hiện mọi cập nhật case giữa các request** khi chưa có ledger; đây là danh sách live, không dùng để cam kết snapshot export. Khi cần đọc toàn bộ nhất quán, dùng CSV.
- Thiếu/sai scope/filter/sort/page size/cursor → 422; statement timeout 5 giây, transaction timeout 15 giây hoặc DB unavailable → 503 đã sanitize. Không có PostgreSQL không giả dữ liệu rỗng. Không cache list trong task này.

Ví dụ: `GET /action-list?scope_path=vn.xanh_ha_noi&status=NEW,REOPENED&sort=DUE_AT&page_size=50`, kèm bearer header. Dùng `meta.next_cursor` cho page tiếp theo với cùng filter/quyền; đổi status/assignee/severity/component/sort/scope/mode yêu cầu bắt đầu lại.

`ActionListHttpIntegrationTest` chạy Spring Boot HTTP thật + PostgreSQL 15 riêng: auth/GLOBAL/revocation, parity filter CSV, các sort/timestamp tie/NULL, closed/empty, cursor context, page 200/201, ID Unicode/delimiter, validation, timeout/outage và race case/grant. `ActionListCursorCodecTest` kiểm tra canonical/không nhập nhằng context, round-trip precision và cursor malformed. Chưa benchmark hoặc kiểm chứng UAT.

CSV renderer: 16 cột domain theo header cố định, UTF-8 không BOM, CRLF, quote mọi ô, nhân đôi dấu quote, NULL thành ô rỗng; tối đa 10.000 dòng. Chỉ nhận dữ liệu đã được caller phân quyền, không tự query.
Ô có nguy cơ formula (kể cả whitespace/full-width/control prefix) được thêm TAB trong quoted field theo [OWASP](https://community.owasp.org/attacks/CSV_Injection); TAB là một phần dữ liệu xuất, cần giữ khi đọc lại. Chưa kiểm chứng hành vi mọi spreadsheet hoặc sau khi người dùng lưu lại file.

## HTTP CSV export

`GET /action-list/export.csv` dùng `Authorization: Bearer <report-read-token>` từ `REPORT_API_TOKENS`, không dùng credential ghi/backfill.
`scope_path` bắt buộc. Filter `status` nhận enum cách nhau bằng comma hoặc lặp tham số; `severity`, `assignee`, `component`, `sort` dùng cùng `ActionListFilters` và PostgreSQL query như list.
Mặc định xuất ca mở, sort LAST_SEEN_DESC. Đọc ca đóng: `status=RESOLVED,WONT_FIX`; đọc mọi trạng thái: truyền đủ sáu enum.
Không nhận cursor hoặc page-size để cắt export: đọc mọi trang bằng keyset nội bộ 200 dòng và lookahead cho cap, cùng thứ tự của query list.

Auth filter xác thực caller server trước controller. Grants còn hiệu lực được đọc trong cùng transaction mới, read-only/REPEATABLE READ với mọi page.
Case/grant đổi sau khi snapshot được pin không làm export trộn trạng thái hoặc bỏ/trùng dòng; request tiếp theo đọc lại grants và phản ánh revocation.
Không giữ transaction DB khi encode hoặc gửi CSV; rows/filter/context đã đọc là immutable. HTTP chỉ gửi attachment sau khi mọi cap và kiểm tra budget đã pass.

| Kết quả | HTTP |
| --- | --- |
| Thiếu/sai token, credential rỗng | 401 |
| Không có grant hoặc scope vượt quyền | 403 |
| Thiếu/sai scope, filter/status/sort sai, vượt cap dòng/byte | 422, body JSON lỗi; không gửi CSV cắt cụt |
| SQL bị timeout, hết budget đọc/encode, DB không kết nối được | 503, body JSON lỗi; không lộ SQL |
| Không có case khớp filter | 200, CSV chỉ có header |

Response có `Content-Type: text/csv;charset=UTF-8`, attachment `action-list.csv`, `Cache-Control: no-store`, `X-Content-Type-Options: nosniff`.
`X-Export-Manifest` là JSON UTF-8 mã hóa Base64URL không padding để filter chứa CR/LF không thể chèn response header:

- `schema_version=1`, `row_count`, `scope_path`, `include_descendants`.
- `filters.status` đã canonical/sort, `severity`, `assignee`, `component`, `sort`.
- `read_transaction_started_at`: timestamp thật của transaction PostgreSQL, UTC ISO-8601, chỉ là thời điểm bắt đầu đọc.
- `data_as_of=null`, `dataset_version=null`: ledger committed version chưa có; không diễn giải read timestamp thành committed watermark/freshness.

| Biến backend | Mặc định | Phạm vi |
| --- | --- | --- |
| `ACTION_LIST_EXPORT_MAX_ROWS` | `10000` | 1–10000 |
| `ACTION_LIST_EXPORT_MAX_BYTES` | `8388608` (8 MiB) | 1024–67108864, tính trên byte UTF-8 |
| `ACTION_LIST_EXPORT_TIMEOUT` | `PT30S` | budget đọc/encode 1ms–5min |
| `ACTION_LIST_EXPORT_QUERY_TIMEOUT` | `PT5S` | 1ms–budget tổng |

Per-statement timeout dùng PostgreSQL `SET LOCAL statement_timeout`, thu hẹp theo budget còn lại từng page.
Budget đọc dùng monotonic clock và transaction timeout; controller kiểm tra tổng budget trước gửi CSV. Chờ lấy connection còn chịu timeout của datasource/pool; encode đồng bộ được kiểm tra khi hoàn tất, không phải preemption CPU.
Cap byte được kiểm tra trong khi encode từng record; cap dòng từ chối khi gặp dòng vượt giới hạn, trước khi tải thêm toàn bộ dataset.
Giá trị cấu hình ngoài phạm vi làm startup fail; không thay mặc định scheduler hoặc cấu hình deploy.

Ví dụ lưu body và manifest header riêng, token đọc chỉ nằm ở header request:

```bash
curl --fail-with-body -D /tmp/action-list.headers -o /tmp/action-list.csv \
  -H "Authorization: Bearer $REPORT_READ_TOKEN" \
  --get "$REPORT_API_URL/action-list/export.csv" \
  --data-urlencode 'scope_path=vn.xanh_ha_noi' \
  --data-urlencode 'sort=CASE_ID'
```

PostgreSQL integration kiểm tra CSV qua nhiều page, ba scope/sort, filter/ca đóng, empty, row/byte cap, query/total timeout, connection failure và cập nhật case/grant giữa các page.
Spring Boot context với PostgreSQL thật kiểm tra wiring, filter và binding cấu hình; Python CSV parser đối soát artifact multiline/formula với manifest. Không chạy outage/reset trên demo/UAT.

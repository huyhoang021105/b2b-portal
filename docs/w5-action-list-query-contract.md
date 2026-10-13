# Action List — query contract

Query/fixture cho GET `/action-list` và HTTP `GET /action-list/export.csv`. GET list, opaque cursor codec và PATCH vẫn chưa đăng ký.
Đọc trạng thái hiện tại từ `ops.error_case`, tái sử dụng domain/row mapper lifecycle; không có migration mới.

- Caller phải xác thực và resolve grants qua `ReportAccessService`. Scope bắt buộc: SELF_ONLY dùng `=`, subtree/GLOBAL dùng `<@` node đã chọn. Tenant NULL không hiện trong report scoped.
- Status mặc định gồm NEW, ACKNOWLEDGED, IN_PROGRESS, REOPENED. Truyền tập status cụ thể để đọc ca đóng hoặc mọi trạng thái; tập rỗng không hợp lệ. Severity/assignee/component là filter chính xác, null nghĩa không lọc; chuỗi trống không hợp lệ.
- Sort whitelist: LAST_SEEN_DESC (mặc định, timestamp DESC/id ASC), DUE_AT (ASC NULLS LAST/id ASC), CASE_ID (ASC). ID là VARCHAR, không chuyển sang long. Timestamp giữ precision PostgreSQL, không cắt xuống giây.
- SQL áp scope và mọi filter trước keyset/LIMIT. Page size 1–200; lấy thêm một dòng để biết có trang kế tiếp, không dùng OFFSET. `next` là vị trí nội bộ có kiểu, null ở trang cuối; DUE_AT xử lý cả chuyển sang NULL và phân trang giữa các NULL.
- Không có input tên cột SQL; sort enum và predicate là hằng số, các giá trị được bind. Query timeout được đổi thành QueryTimeoutException để HTTP handler sau này trả 503.
- Keyset được kiểm chứng không trùng/bỏ dòng trên dataset cố định. Case có thể đổi status/assignee/last_seen_at giữa các request; chưa cam kết snapshot xuyên trang. Opaque cursor ở HTTP task phải bind sort/filter/scope/policy và dataset version để phát hiện context đổi.

Fixture chỉ chạy trong PostgreSQL test riêng, gồm ba mode scope, root khác/tenant gần tên/tenant NULL, ca đóng/reopen, assignee/deadline NULL và timestamp trùng có microsecond.
Không dùng job-run metadata thay cho version Action List; `data_as_of` theo committed dataset version và PATCH PermissionChecker cần port dùng chung của J1.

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

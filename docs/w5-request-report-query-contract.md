# Request Report — query contract

Hai endpoint HTTP `/reports/requests/hourly` và `/requests/top-errors` dùng nền query/fixture bên dưới. Adapter đọc `ops.request_log`, không dùng rollup toàn hệ thống thiếu tenant và không thay grain; version writer nằm ở migration V26 mới.

- Caller phải được xác thực và resolve grants qua `ReportAccessService` trước khi tạo query. Scope dùng `=` cho SELF_ONLY, `<@` cho subtree/GLOBAL; filter quyền nằm trước aggregate và LIMIT.
- Cửa sổ Instant `[from, to)`, dài tối đa 31 ngày. Bucket theo giờ Asia/Ho_Chi_Minh, trả Instant. Component/route là filter chính xác, giá trị bound; null nghĩa là không lọc, chuỗi trống không hợp lệ.
- Hourly grain: `(bucket_hour, component, route_template)`, gom mọi error category. Tổng gồm mọi outcome; lỗi gồm CLIENT_ERROR, SERVER_ERROR, TIMEOUT. TIMEOUT có HTTP status 0 vẫn là lỗi. Tỷ lệ là phần trăm 0–100, làm tròn 2 chữ số.
- p50/p95/p99 tính bằng percentile_cont trên duration thô của đúng nhóm, đơn vị ms; giữ phần nội suy, không làm tròn sang integer hoặc cộng/trung bình percentile giữa nhóm.
- Top Errors grain: `(component, route_template, error_category, error_code)` trên request lỗi. Category null → NONE, code null giữ null. Denominator gồm mọi request của cùng component/route trong toàn cửa sổ đã lọc quyền, không chỉ lỗi hoặc giờ có lỗi.
- Top Errors sort: error_count DESC, component/route/category/code ASC, code null cuối; limit 1–100. Hourly sort theo bucket/component/route; quá 1000 dòng thì yêu cầu thu hẹp query, không trả kết quả cắt cụt.
- Khoảng không có request trả list rỗng, không giả nhóm 0; route chỉ SUCCESS không có Top Errors. Timeout JDBC mặc định khi tích hợp dự kiến 5 giây; SQLState 57014 được đổi thành QueryTimeoutException để web handler trả 503.

Fixture `src/test/resources/requestreport/scoped-requests.sql` chỉ chạy trong PostgreSQL test riêng: 02:00 +07, ba mode scope, tenant gần tên và root khác, TIMEOUT, category/code null, ranh giới thời gian và percentile có phần lẻ. Kiểm thử dùng timezone server Pacific/Chatham để phát hiện phụ thuộc timezone phiên DB.

## HTTP contract

- Bearer token từ `REPORT_API_TOKENS`; caller do server resolve, không nhận caller/grants từ client. Không có token hoặc token sai → 401; không có grant hoặc scope vượt quyền → 403. Grants được đọc lại cho mỗi request.
- Bắt buộc `scope_path`, `from`, `to`. Thời gian ISO-8601 có timezone, ví dụ `2026-09-22T02:00:00+07:00` hoặc `2026-09-21T19:00:00Z`; `[from,to)` tối đa 31 ngày. GLOBAL cũng phải chọn một node. Optional `component`, `route` dùng exact match. Top Errors có `limit` mặc định 20, hợp lệ 1–100.
- Thiếu/sai tham số, khoảng không hợp lệ hoặc hourly vượt 1000 dòng → 422. Query timeout 5 giây hoặc mất kết nối DB trong đọc grants/query → 503 với error envelope đã sanitize. Không có PostgreSQL không trả giả dữ liệu rỗng.
- HTTP 200 trả `{ "data": [...], "meta": { "data_as_of": "...", "generated_at": "...", "revision": 1, "next_cursor": null } }`, `Cache-Control: no-store`. Không có dữ liệu trả `data: []`. Hourly đã giới hạn kích thước và Top Errors là top-N, không phân trang bằng cursor.
- Field dữ liệu là snake_case, gồm `bucket_hour`, `route_template`, `total_requests`, `error_count`, `error_rate_pct`, `client_error_4xx`, `server_error_5xx`, `timeout_count`; hourly thêm `p50_duration_ms`/`p95_duration_ms`/`p99_duration_ms`, Top Errors thêm `error_category`/`error_code`. Category/code null theo query contract bên trên.
- V26 theo dõi raw Request bằng counter BIGINT trong transaction ghi; `revision` cộng counter các ngày +07 được đọc và `data_as_of` là max watermark ledger. Khoảng chưa từng có dữ liệu giữ null; scope/query rỗng vẫn có thể có version vì ledger theo dataset/ngày, không theo caller. `generated_at` là thời điểm read transaction, không thay watermark. Grant/version/rows hoặc cache hit cùng snapshot REPEATABLE READ. Hai route dùng Redis chung với key scope/mode/range/filter/limit/version; Redis lỗi fallback DB. Xem `docs/w5-j2-alerts-and-request-version.md`.

Ví dụ gọi hourly (dùng token qua biến môi trường local):

```bash
curl --get "$REPORT_API_URL/reports/requests/hourly" \
  -H "Authorization: Bearer $REPORT_READ_TOKEN" \
  --data-urlencode 'scope_path=vn.xanh_ha_noi' \
  --data-urlencode 'from=2026-09-22T02:00:00+07:00' \
  --data-urlencode 'to=2026-09-22T04:00:00+07:00' \
  --data-urlencode 'component=fleet' --data-urlencode 'route=/vehicles'
```

`RequestReportHttpIntegrationTest` chạy app HTTP thật với PostgreSQL 15 riêng: auth/scope/revocation, validation, half-open range, percentile fractions, denominator, row cap và timeout. Chưa kiểm chứng trên UAT hoặc benchmark khi ingest.

Ingest hiện ghi `ops.ingest_event`, chưa có writer production cho `ops.request_log`. Fixture không phải log collector. Cache/MV/benchmark dùng nền query này khi hạ tầng chung sẵn sàng.

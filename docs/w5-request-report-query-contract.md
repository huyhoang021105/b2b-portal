# Request Report — query contract

Đây là nền query/fixture cho `/reports/requests/hourly` và `/requests/top-errors`; chưa đăng ký HTTP endpoint hoặc response metadata. Adapter đọc `ops.request_log`, không dùng rollup toàn hệ thống thiếu tenant và không thay grain/migration hiện có.

- Caller phải được xác thực và resolve grants qua `ReportAccessService` trước khi tạo query. Scope dùng `=` cho SELF_ONLY, `<@` cho subtree/GLOBAL; filter quyền nằm trước aggregate và LIMIT.
- Cửa sổ Instant `[from, to)`, dài tối đa 31 ngày. Bucket theo giờ Asia/Ho_Chi_Minh, trả Instant. Component/route là filter chính xác, giá trị bound; null nghĩa là không lọc, chuỗi trống không hợp lệ.
- Hourly grain: `(bucket_hour, component, route_template)`, gom mọi error category. Tổng gồm mọi outcome; lỗi gồm CLIENT_ERROR, SERVER_ERROR, TIMEOUT. TIMEOUT có HTTP status 0 vẫn là lỗi. Tỷ lệ là phần trăm 0–100, làm tròn 2 chữ số.
- p50/p95/p99 tính bằng percentile_cont trên duration thô của đúng nhóm, đơn vị ms; giữ phần nội suy, không làm tròn sang integer hoặc cộng/trung bình percentile giữa nhóm.
- Top Errors grain: `(component, route_template, error_category, error_code)` trên request lỗi. Category null → NONE, code null giữ null. Denominator gồm mọi request của cùng component/route trong toàn cửa sổ đã lọc quyền, không chỉ lỗi hoặc giờ có lỗi.
- Top Errors sort: error_count DESC, component/route/category/code ASC, code null cuối; limit 1–100. Hourly sort theo bucket/component/route; quá 1000 dòng thì yêu cầu thu hẹp query, không trả kết quả cắt cụt.
- Khoảng không có request trả list rỗng, không giả nhóm 0; route chỉ SUCCESS không có Top Errors. Timeout JDBC mặc định khi tích hợp dự kiến 5 giây; SQLState 57014 được đổi thành QueryTimeoutException để web handler trả 503.

Fixture `src/test/resources/requestreport/scoped-requests.sql` chỉ chạy trong PostgreSQL test riêng: 02:00 +07, ba mode scope, tenant gần tên và root khác, TIMEOUT, category/code null, ranh giới thời gian và percentile có phần lẻ. Kiểm thử dùng timezone server Pacific/Chatham để phát hiện phụ thuộc timezone phiên DB.

Ingest hiện ghi `ops.ingest_event`, chưa có writer production cho `ops.request_log`. Fixture không phải log collector. HTTP adapter, auth/status test và metadata `data_as_of` theo dataset version sẽ được tích hợp ở task tiếp theo; không dùng occurred_at hoặc job không liên quan để giả watermark commit. Cache/MV/benchmark dùng nền query này khi hạ tầng chung sẵn sàng.

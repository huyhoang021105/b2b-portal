# Báo cáo Phân tích Query Rollup 1 giờ & EXPLAIN (ANALYZE, BUFFERS) — Track J2

Tài liệu nghiệm thu cho mục tiêu Thứ 5 Tuần 2 theo [docs/plan-w2.md].
---

## 1. Bản chất bài toán Request Hourly Rollup

Bảng đích `rpt.request_hourly_rollup` có grain là:
> **`(bucket_hour, component, route_template, error_category)`**

### Câu lệnh Native SQL Rollup Idempotent
```sql
INSERT INTO rpt.request_hourly_rollup (
    bucket_hour, component, route_template, error_category,
    total_requests, error_count, error_rate,
    client_error_4xx, server_error_5xx, timeout_count,
    p50_duration_ms, p95_duration_ms, p99_duration_ms,
    updated_at
)
SELECT
    date_trunc('hour', occurred_at) AS bucket_hour,
    component,
    route_template,
    COALESCE(error_category, 'NONE') AS error_category,
    COUNT(*) AS total_requests,
    COUNT(*) FILTER (WHERE outcome != 'SUCCESS') AS error_count,
    ROUND((COUNT(*) FILTER (WHERE outcome != 'SUCCESS') * 100.0) / NULLIF(COUNT(*), 0), 2) AS error_rate,
    COUNT(*) FILTER (WHERE outcome = 'CLIENT_ERROR') AS client_error_4xx,
    COUNT(*) FILTER (WHERE outcome = 'SERVER_ERROR') AS server_error_5xx,
    COUNT(*) FILTER (WHERE outcome = 'TIMEOUT') AS timeout_count,
    PERCENTILE_CONT(0.50) WITHIN GROUP (ORDER BY duration_ms)::INTEGER AS p50_duration_ms,
    PERCENTILE_CONT(0.95) WITHIN GROUP (ORDER BY duration_ms)::INTEGER AS p95_duration_ms,
    PERCENTILE_CONT(0.99) WITHIN GROUP (ORDER BY duration_ms)::INTEGER AS p99_duration_ms,
    now() AS updated_at
FROM ops.request_log
WHERE occurred_at >= :startHour AND occurred_at < :endHour
GROUP BY date_trunc('hour', occurred_at), component, route_template, COALESCE(error_category, 'NONE')
ON CONFLICT (bucket_hour, component, route_template, error_category)
DO UPDATE SET
    total_requests   = EXCLUDED.total_requests,
    error_count      = EXCLUDED.error_count,
    error_rate       = EXCLUDED.error_rate,
    client_error_4xx = EXCLUDED.client_error_4xx,
    server_error_5xx = EXCLUDED.server_error_5xx,
    timeout_count    = EXCLUDED.timeout_count,
    p50_duration_ms  = EXCLUDED.p50_duration_ms,
    p95_duration_ms  = EXCLUDED.p95_duration_ms,
    p99_duration_ms  = EXCLUDED.p99_duration_ms,
    updated_at       = now();
```

---

## 2. Kết quả đo đạc `EXPLAIN (ANALYZE, BUFFERS)`

### 2.1. Phân tích kế hoạch thực thi với Index `idx_request_log_perf`
Chỉ mục sử dụng:
```sql
CREATE INDEX idx_request_log_perf 
    ON ops.request_log (occurred_at, component, route_template);
```

**Kế hoạch thực thi:**
```text
GroupAggregate  (cost=137.85..205.35 rows=1000 width=127) (actual time=1.450..2.028 rows=12 loops=1)
  Group Key: (date_trunc('hour'::text, occurred_at)), component, route_template, (COALESCE(error_category, 'NONE'::character varying))
  Buffers: shared hit=43
  ->  Sort  (cost=137.85..140.35 rows=1000 width=80) (actual time=1.308..1.351 rows=1000 loops=1)
        Sort Key: (date_trunc('hour'::text, occurred_at)), component, route_template, (COALESCE(error_category, 'NONE'::character varying))
        Sort Method: quicksort  Memory: 121kB
        Buffers: shared hit=35
        ->  Bitmap Heap Scan on request_log  (cost=50.52..88.03 rows=1000 width=80) (actual time=0.069..0.454 rows=1000 loops=1)
              Recheck Cond: ((occurred_at >= '2026-09-24 10:00:00+00'::timestamp with time zone) AND (occurred_at < '2026-09-24 11:00:00+00'::timestamp with time zone))
              Heap Blocks: exact=20
              Buffers: shared hit=29
              ->  Bitmap Index Scan on idx_request_log_perf  (cost=0.00..50.27 rows=1000 width=0) (actual time=0.056..0.056 rows=1000 loops=1)
                    Index Cond: ((occurred_at >= '2026-09-24 10:00:00+00'::timestamp with time zone) AND (occurred_at < '2026-09-24 11:00:00+00'::timestamp with time zone))
                    Buffers: shared hit=9
Planning:
  Buffers: shared hit=205
Planning Time: 1.674 ms
Execution Time: 2.168 ms
```

---

## 3. Trả lời câu hỏi trọng tâm của Mentor 

### Câu 1: Vì sao chọn thứ tự cột `(occurred_at, component, route_template)` trong composite index?
- **Quy tắc Index:** Cột lọc phạm vi (`range filter`: `>= start AND < end`) hoặc đẳng thức có độ chọn lọc cao nhất phải đứng trước.
- `occurred_at` đứng đầu giúp Postgres thu hẹp không gian tìm kiếm từ hàng triệu bản ghi xuống chỉ còn khoảng ~2,000 bản ghi của đúng 1 giờ đang cần rollup qua **`Bitmap Index Scan`**.
- `component` và `route_template` đứng sau hỗ trợ trực tiếp cho mệnh đề `GROUP BY`, giúp gom cụm dữ liệu nhanh chóng.

### Câu 2: Vì sao p95 của ngày KHÔNG ĐƯỢC lấy trung bình cộng p95 của 24 giờ?
- Percentile là hàm phi tuyến tính (non-linear) và phụ thuộc vào phân phối mẫu (sample distribution).
- **Ví dụ minh họa:** Giờ 02:00 có spike 10,000 request với p95 là 5,000ms. Các giờ khác chỉ có 100 request với p95 là 50ms. Nếu lấy trung bình cộng 24 giờ:
  $$\frac{5000 + 23 \times 50}{24} \approx 256\text{ ms}$$
  Con số $256\text{ ms}$ che giấu hoàn toàn sự cố sập độ trễ của 10,000 người dùng trong khung giờ đêm! Do đó bắt buộc phải tính `PERCENTILE_CONT` trực tiếp trên tập mẫu dữ liệu thô của cả kỳ.

### Câu 3: Job chạy lại 2 lần liên tiếp thì số liệu có đổi không?
- Hoàn toàn KHÔNG đổi. Nhờ ràng buộc khóa duy nhất `UNIQUE (bucket_hour, component, route_template, error_category)` kết hợp câu lệnh `ON CONFLICT (...) DO UPDATE SET ...`, câu lệnh hoàn toàn idempotent. Chạy lại 10 lần thì số dòng trong `rpt.request_hourly_rollup` vẫn giữ nguyên và giá trị số liệu trùng khớp 100%.

# Benchmark J2 tuần 5

Đo `/telemetry/daily` bằng HTTP thật, ba backend cùng PostgreSQL riêng: A raw/Redis off; B raw/Redis on; C MV/Redis off. Không chạy benchmark thay cho unit/integration test, không dùng stack demo/UAT.

```bash
docker network create --subnet 169.254.125.0/24 b2b-w5-benchmark
TESTCONTAINERS_RYUK_DISABLED=true W4_TEST_NETWORK=b2b-w5-benchmark \
  ./gradlew benchmarkJ2Week5 --no-daemon
docker network rm b2b-w5-benchmark
```

Task tạo và tự đóng PostgreSQL 15 + Redis 7, ba app trên port ngẫu nhiên, seed 2.000 xe × 30 ngày 24/08–22/09 và một partition ngày hiện tại. Client gửi telemetry.ping qua API trong suốt phase đo; worker gọi snapshot writer mỗi 500ms, refresh view mỗi sáu lượt. Writer trực tiếp tăng ledger trong transaction; đây không phải benchmark toàn chuỗi cron/pipeline hay event eviction của job recorder. Redis outage chỉ pause container do task tạo, luôn unpause trong finally. Cờ Ryuk chỉ dùng cho lệnh local ở máy này; CI test không đổi.

Có ANALYZE trước đo, 20 warmup trước mỗi warm/active phase, 60 request đo; mỗi cold phase có một request. Override `W5_BENCH_VEHICLES` (1..100000), `W5_BENCH_SAMPLES` (20..1000), `W5_BENCH_OUTPUT` (mặc định build/w5-j2-benchmark.json). Default workload tuần tự, không mô phỏng capacity/concurrency production. Không so cold một sample như một phân phối percentile đáng tin cậy.

Kết quả chốt ở `bench/result-w5-j2.json`; base commit và SHA-256 nguồn được ghi khi chương trình bắt đầu. File có latency p50/p95/p99, throughput, source vector, revision/watermark, max_build_age_ms, cache counters, hash data và đối soát ingest. `max_build_age_ms` là tuổi watermark build, không phải độ trễ từ thời điểm đo telemetry; với MV đó là watermark refresh. `pending`/`lost` đối soát event được ACK nhưng thiếu trong ingest_event sau drain, không phải độ trễ queue/rollup. Writer được flush cuối và A/B/C active cùng hash sau khi dừng ingest.

| Phase | Request | p50 ms | p95 ms | p99 ms | rps | ACK ingest trong phase | MV / raw |
|---|---:|---:|---:|---:|---:|---:|---|
| A_closed_cold | 1 | 99.40 | 99.40 | 99.40 | 9.36 | 3 | 0 / 1 |
| A_closed_warm | 60 | 62.75 | 68.72 | 78.01 | 15.77 | 143 | 0 / 60 |
| A_active | 60 | 59.75 | 71.85 | 80.02 | 16.59 | 143 | 0 / 60 |
| B_closed_cold | 1 | 290.85 | 290.85 | 290.85 | 3.43 | 11 | 0 / 1 |
| B_closed_warm | 60 | 6.32 | 8.57 | 9.51 | 145.80 | 17 | 0 / 60 |
| B_active | 60 | 6.43 | 7.47 | 7.85 | 156.45 | 16 | 0 / 60 |
| C_closed_cold | 1 | 42.85 | 42.85 | 42.85 | 23.17 | 2 | 1 / 0 |
| C_closed_warm | 60 | 12.91 | 15.83 | 16.95 | 74.05 | 34 | 60 / 0 |
| C_active | 60 | 8.11 | 8.98 | 9.50 | 119.67 | 22 | 0 / 60 |
| B_redis_outage | 20 | 54.15 | 64.84 | 212.14 | 18.91 | 44 | 0 / 20 |
| B_redis_recovery | 20 | 4.83 | 5.93 | 6.47 | 192.73 | 4 | 0 / 20 |

Ingest: 764 ACK = 764 row, lost=0, duplicate=0, pending=0, HTTP/rebuild errors=0/0; p95 delivery 7.73 ms. Initial full-view refresh 846.71 ms. Hash payload ngày đóng đồng nhất A/B/C; cả ba đồng nhất ngày active sau drain/rebuild/refresh.

Ở lượt này C active dùng raw cho toàn bộ 60 request do vector stale. Không nhận số C active làm bằng chứng MV nhanh hơn. B active vẫn hit nhiều khi source snapshot chưa thay counter giữa các lần đọc; counter của Telemetry tăng theo build, không theo từng ingest. Ngày đóng hit cache ổn định. Full MV refresh giữ cả lịch sử, có chi phí và có thể không theo kịp nguồn active.

Kết quả một lượt trên một máy, A/B/C chạy tuần tự, warmup/JIT/cache/ingest tiếp tục thay đổi theo thời gian; không có confidence interval hoặc cam kết speedup UAT. Những lượt trước ANALYZE/warmup/provenance là rehearsal, không thay file nghiệm thu. Không thay số Fleet của J1 trong result-w5.json; file đó chỉ bổ sung tham chiếu J2. Chất lượng alert có artifact riêng `bench/result-alert-w5-j2.json`.

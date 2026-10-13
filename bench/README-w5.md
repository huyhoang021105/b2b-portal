# Benchmark A/B/C tuần 5 — `GET /reports/fleet-trend` khi ingest đang chạy

`result-w5.json` là kết quả một lượt chạy thật (`w5-20261013T042417Z`, commit `c678e93`, cây làm việc sạch) trên máy 16 CPU, Docker 29.8.1, stack riêng `b2b-w5-bench`. Số liệu chỉ đúng cho cấu hình này, không dùng làm cam kết cho môi trường khác.

## Cách đo

| Cấu hình | Đường đọc | Bật bằng |
|---|---|---|
| A | `rpt.fleet_daily_rollup`, Redis tắt | `REPORT_CACHE_ENABLED=false` |
| B | Như A, thêm cache Redis (key = filter quyền + version dữ liệu) | `REPORT_CACHE_ENABLED=true` |
| C | `rpt.mv_fleet_trend` đã refresh, Redis tắt | `REPORT_FLEET_TREND_MV=true` |

- Dữ liệu: 30 ngày golden (seed 42), job chạy đủ 30 ngày, nên MV được refresh sau mỗi lần rollup. Bảng và MV đều có 210 dòng (7 scope × 30 ngày).
- Workload: 14 request cố định (7 scope × dải 7 và 30 ngày), chia round-robin cho 8 thread, token GLOBAL. Mỗi cấu hình gồm: một lượt cold (mỗi request một lần, sau `FLUSHALL`), warmup 10 s, đo 60 s.
- Trong suốt thời gian đo, một client `--mode bench` liên tục đẩy bản tin. Sau đó so số bản tin client nhận ACK với `ops.ingest_event` của đúng run.
- Đúng số: sau mỗi cấu hình, lấy sha256 của `data` cho cả 14 request và so với A. Cả 5 lượt đều `same_data_as_A: true`.

## Kết quả

| Cấu hình | p50 (ms) | p95 (ms) | p99 (ms) | req/s | p95 lượt cold (ms) | Cache hit / miss |
|---|---:|---:|---:|---:|---:|---|
| A | 4,41 | 8,20 | 10,36 | 1.665 | 45,3 | — |
| B | 4,44 | 7,98 | 10,14 | 1.665 | 263,3 | 116.054 / 14 |
| C | 4,54 | 8,35 | 10,48 | 1.617 | 38,4 | — |
| B, Redis bị pause 30 s | 5,44 | 9,28 | 11,08 | 1.356 | — | 48 lỗi, 81.328 lần bỏ qua Redis |
| B, sau khi Redis chạy lại | 5,62 | 9,04 | 10,67 | 1.375 | — | 48.356 hit |

Ingest trong lúc đo (mỗi cấu hình A/B/C): khoảng 224–227 event/s, p95 giao event 8,4–8,6 ms. **Mất 0, trùng 0, còn chờ 0** ở cả ba cấu hình.

## Đọc kết quả (không làm đẹp số)

1. **Cache và MV không làm `fleet-trend` nhanh hơn ở quy mô này.** Chênh lệch p95 giữa A/B/C nằm trong khoảng ±0,4 ms, nhỏ hơn độ dao động giữa các lượt. Query trend chỉ là index scan trên 210 dòng. Phần lớn thời gian của mỗi request nằm ở những việc mà cache không bỏ qua được: tra grants (auth), đọc `meta` từ `ops.job_run_log`, đọc version dữ liệu cho cache key, cộng serialize JSON. Nút thắt hiện tại **không phải** query rollup.
2. **Redis chết vẫn trả 200.** 100% request thành công. p95 tăng khoảng 1,3 ms so với B. 48 request (8 thread × 6 lần mở lại breaker trong 30 s) chịu timeout 200 ms; mọi request khác bỏ qua Redis nhờ khoảng pause 5 s.
3. **Phục hồi không trả dữ liệu cũ.** Key chứa version dữ liệu, nên entry cũ không bao giờ khớp với một build mới. Sau khi Redis chạy lại, dữ liệu vẫn giống A.
4. **p95 lượt cold của B cao (263 ms)** vì request đầu tiên phải mở kết nối Lettuce tới Redis. Đây là chi phí một lần sau mỗi lần khởi động, không phải chi phí của mỗi lần miss.
5. **MV:** kết quả giống hệt bảng, và luôn tươi theo `job_run_log`. Nó không đem lại lợi ích vì `fleet_daily_rollup` bản thân đã là bảng tổng hợp. Vì vậy MV để **tắt mặc định**, chỉ dùng cho cấu hình C.

## Giới hạn

- Chỉ có một quy mô dữ liệu (210 dòng rollup). Muốn thấy tác dụng của cache/MV cần dữ liệu lớn hơn nhiều (nhiều tenant, nhiều năm) hoặc một query tự tính aggregate lúc đọc.
- Lượt Redis bị pause đo khi không có client ingest chạy song song.
- Benchmark chạy app, Postgres, client và bộ tạo tải trên cùng một máy, nên các thành phần tranh CPU với nhau.
- p95 của ingest là thời gian giao event (tính cả retry), không phải latency của từng lần gửi.

## Tái lập

```bash
bash bench/run_w5_abc.sh                     # ~9 phút; ghi bench/result-w5.json
RUN=thu WARMUP=2 MEASURE=5 FALLBACK=5 KEEP=1 RESULT=build/w5-bench/thu.json bash bench/run_w5_abc.sh   # chạy thử nhanh
```

Script build jar trên host và tạo image riêng `b2b-w5-bench-app` / `b2b-w5-bench-client`. Mọi thứ chạy trong project `b2b-w5-bench` (subnet `169.254.105.0/24`, không publish port nào), nên không đụng stack demo. Artifact của từng lượt (JSON của từng cấu hình, manifest event của client, log seed) nằm ở `build/w5-bench/<run>/`, ngoài Git.

# Thư mục chứa kết quả đo thông lượng benchmark hằng tuần

## 1. Thông số môi trường thử nghiệm (Benchmark Machine Specs)

| Hạng mục | Thông số |
|---|---|
| **CPU** | Intel(R) Core(TM) Ultra 7 155U (14 vCPUs) |
| **RAM** | 16 GB |
| **Hệ điều hành** | Linux x86_64 (Ubuntu 24.04 LTS / Kernel 6.8+) |
| **Container Engine** | Docker Compose v2 (PostgreSQL 15-alpine) |
| **Runtime & Framework** | Java 17 (Eclipse Temurin) + Spring Boot 3.3.4 |
| **Client Generator** | Python 3.12 (urllib client streaming) |

---

## 2. Kết quả đo B1 Tuần 2 (`bench/result-w2.json`)

- **Bản tin:** `telemetry.ping` (khoảng 300–400 bytes) và `ops.error` (khoảng 350–450 bytes)
- **Cơ chế ghi:** `INSERT INTO ops.ingest_event ... ON CONFLICT (event_id) DO NOTHING`
- **Cam kết:** Commit DB thành công mới trả HTTP 200 (không ACK trước)
- **Tiêu chuẩn bắt buộc:**
  + `lost_count = 0` (100% bản tin được xử lý thành công)
  + `duplicated_count = 0` (Idempotent, không có bản ghi trùng lặp)

> Số đo ở mục này là lần chạy đầu (1 client, 10 giây, máy ở mục 1). Từ mục 3, `result-w2.json` được thay bằng lần đo `--scale client=3`, 60 giây.

---

## 3. B1 với `--scale client=3` (J1)

### 3.1. Máy đo

| Hạng mục | Thông số |
|---|---|
| **CPU** | Intel(R) Core(TM) 7 240H (16 luồng) |
| **RAM** | 15 GiB |
| **Hệ điều hành** | Ubuntu 24.04.5 LTS, kernel 6.17.0-1032-oem |
| **Docker** | Engine 29.8.1, Compose 5.5.1 |
| **Stack** | `postgres:15-alpine`, app + 3 client cùng máy (client và server tranh CPU với nhau) |

### 3.2. Đo thế nào

- Mỗi client gửi tuần tự (một request xong mới gửi request sau) trong 60 giây. Tỉ lệ bản tin: 40% `telemetry.ping`, 30% `ops.error`, 30% `vehicle.state.changed`.
- `event_id` = uuid5 của `(run_id, client_id, seq)`. `client_id` mặc định là hostname của container, nên 3 replica không bao giờ gửi trùng id. Trước đây cả 3 dùng chung seed nên gửi cùng bộ id: server báo đúng là trùng, nhưng kết quả lại bị hiểu thành FAIL.
- Payload của mỗi bản tin có `bench_run` và `bench_client`. Nhờ đó `aggregate_b1.py` đếm được đúng các dòng của lần đo này trong DB.
- Xe trong bench có `vehicle_id` từ 9 000 001 trở lên, không đụng xe 1001..1200 của `ground_truth_fleet.json`. Dù vậy, hãy đo trên stack riêng (`down -v`) để bảng `ops.ingest_event` của lần kiểm tra số liệu không lẫn bản tin bench.

| Số trong `result-w2.json` | Nghĩa | Lấy từ |
|---|---|---|
| `throughput_msg_per_sec` | Tổng số bản tin được ACK / thời gian chạy dài nhất trong các client | Client |
| `p95_latency_ms` | p95 gộp từ histogram 0,1 ms của mọi client (lấy cận trên của bucket) | Client |
| `lost_count` | Được ACK (HTTP 200) nhưng **không có trong DB**. Khác 0 nghĩa là ACK trước khi commit | Client + DB |
| `duplicated_count` | Dòng trùng trong DB + id bị server báo trùng dù mỗi id chỉ gửi một lần | Client + DB |
| `rejected_count` | Request không nhận được HTTP 200 (timeout, 4xx, 5xx) | Client |
| `per_client` | Các số trên tách theo từng replica | |

`status = PASS` khi `lost`, `duplicated` và `rejected` đều bằng 0.

### 3.3. Lệnh chạy lại

```bash
docker compose down -v
CLIENT_MODE=bench BENCH_RUN_ID=w2-scale3 BENCH_DURATION=60 \
  docker compose up -d --build --scale client=3
# chờ khoảng 60 giây cho tới khi cả 3 client thoát (STATUS = Exited (0))
docker compose ps -a client
python3 bench/aggregate_b1.py --run-id w2-scale3
```

Nếu không đặt `CLIENT_MODE`, client chạy `--mode push` như cũ, tức là đẩy bộ dữ liệu 30 ngày.

### 3.4. Kết quả (run `w2-scale3`, 2026-09-29)

| Chỉ số | Giá trị |
|---|---|
| Client | 3 × 60 giây |
| Thông lượng | **653,99 msg/s** (mỗi client khoảng 218 msg/s) |
| p95 | **6,3 ms** |
| Request / dòng trong DB | 39 243 / 39 243 |
| `lost` / `duplicated` / `rejected` | **0 / 0 / 0**, PASS |

So với lần 1 client (496 msg/s, p95 2,53 ms, máy khác): thêm client thì thông lượng tăng nhưng không tăng gấp 3, còn p95 tăng khoảng 2,5 lần. Mỗi client chờ response rồi mới gửi tiếp, nên độ trễ phía server (một lần commit cho mỗi bản tin) đang là giới hạn. Muốn xác nhận nút thắt thì cần so thêm cấu hình, ví dụ 1 và 3 client trên cùng máy này, hoặc thay đổi Hikari pool.

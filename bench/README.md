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

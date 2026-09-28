# B2B Reporting Service

> **Intern Batch 3 — Track J2: Error Report, Action List & Telemetry**  
> Dịch vụ thu thập, tổng hợp và báo cáo dữ liệu hoạt động đội xe B2B, giám sát lỗi vận hành (Ops Error) và đo đạc độ trễ HTTP request theo giờ.

---

## 1. Kiến trúc hệ thống (Clean / Hexagonal Architecture)

Dự án áp dụng mô hình Clean Architecture phân tách rõ ràng giữa Core Domain và Framework:
- **`domain`**: Chứa pure Java entities, value objects và business invariants (không phụ thuộc framework).
- **`application/port`**: Inbound use case interfaces và outbound repository ports.
- **`application/usecase`**: Xử lý logic nghiệp vụ và điều phối dữ liệu.
- **`adapter/in`**: REST Controllers, Request/Response DTOs, Jakarta Validation, Global Exception Handlers.
- **`adapter/out`**: Infrastructure adapters (PostgreSQL với `JdbcTemplate`, In-Memory Store cho unit tests).
- **`bootstrap`**: Đăng ký Bean thủ công tại `BeanConfiguration` đảm bảo Spring IoC decoupled hoàn toàn khỏi Domain logic.

---

## 2. Yêu cầu môi trường & Cài đặt

- **Java**: OpenJDK 21
- **Build tool**: Gradle 8.x / 9.x
- **Container**: Docker 24+ & Docker Compose v2
- **Database**: PostgreSQL 15 (hỗ trợ `ltree`, `uuid-ossp`)

### Khởi chạy môi trường với Docker Compose

```bash
# Khởi động PostgreSQL, Spring Boot App và Client Generator
docker compose up -d --build

# Kiểm tra trạng thái sức khỏe dịch vụ
curl -f http://localhost:8080/actuator/health
```

### Chạy kiểm thử tự động

```bash
# Chạy toàn bộ Unit Tests độc lập không cần database ngoài
./gradlew test --rerun-tasks
```

---

## 3. Endpoints chính

| Method | Endpoint | Mô tả |
|---|---|---|
| `GET` | `/actuator/health` | Healthcheck (Liveness / Readiness probes) |
| `POST` | `/api/v1/events` | Ingest API tiếp nhận sự kiện telemetry / error logs (Idempotent qua `event_id`) |
| `GET` | `/api/v1/errors` | Truy vấn danh sách lỗi vận hành Action List |
| `GET` | `/api/v1/telemetry/daily` | Báo cáo tổng hợp telemetry theo ngày |

---

## 4. Tài liệu kỹ thuật chi tiết

- [docs/explain-w2.md](docs/explain-w2.md): Phân tích hiệu năng câu lệnh Rollup 1 giờ, kế hoạch thực thi `EXPLAIN (ANALYZE, BUFFERS)` và giải đáp câu hỏi nghiệm thu.
- [docs/data-dictionary-j2.md](docs/data-dictionary-j2.md): Từ điển dữ liệu định nghĩa chi tiết 100% các bảng/cột do Track J2 phụ trách.
- [bench/README.md](bench/README.md): Quy trình đo đạc hiệu năng và kết quả benchmark throughput Ingest API.



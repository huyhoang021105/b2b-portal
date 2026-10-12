# B2B Reporting Service

> **Intern Batch 3 — B2B Portal.** J1: Fleet Overview + Organization/User (snapshot theo ngày).
> J2: Error Report/Action List + Telemetry.
> Dịch vụ nhận bản tin xe/telemetry/lỗi, chạy job dựng các bảng báo cáo `rpt.*` theo ngày, phục vụ Report API và
> dashboard Grafana.

---

## 1. Hệ thống làm gì

| Câu hỏi | Bảng | Track |
|---|---|---|
| Hôm D đội xe có bao nhiêu xe, trạng thái, gán driver, thêm/bớt so với D−1/D−7 | `rpt.vehicle_daily_snapshot`, `rpt.fleet_daily_rollup` | J1 |
| Tổ chức/người dùng hôm D | `rpt.org_daily_snapshot`, `rpt.user_daily_snapshot` | J1 |
| Xe nào gửi telemetry, SoH pin, cảnh báo nhiệt | `rpt.telemetry_daily_snapshot`, `rpt.telemetry_daily_rollup` | J2 |
| Lỗi vận hành, ca cần xử lý, SLA | `ops.error_case`, `ops.request_hourly_rollup` | J2 |

Snapshot cần thiết vì câu hỏi "hôm qua có bao nhiêu xe" không tính lại được từ bảng hiện tại: xe có thể đã bị xoá
hoặc đổi trạng thái. Mọi so sánh ngày trước đọc từ snapshot D−1, không đọc lại nguồn.

## 2. Kiến trúc

```mermaid
flowchart LR
    Client["client-generator<br/>(30 ngày có đáp án)"] -->|POST /api/v1/events| App["app :8080<br/>Spring Boot"]
    App --> Raw[("ops.ingest_event")]
    Raw --> Jobs["Pipeline theo ngày<br/>(khóa ShedLock report-write-pipeline)"]
    Jobs --> Rpt[("rpt.*")]
    Jobs --> Log[("ops.job_run_log")]
    Rpt --> API["Report API"]
    Rpt --> Grafana["Grafana :3000"]
```

Clean/Hexagonal, kiểm bằng ArchUnit (`CleanArchitectureTest`): `domain` → `application` (port, usecase) →
`adapter/in` (REST), `adapter/out` (PostgreSQL bằng `JdbcTemplate`), `bootstrap` (đăng ký bean). `domain` và
`application` không import Spring.

Thứ tự pipeline mỗi ngày (decision 006 §5.2): `dim_tenant` refresh → vehicle snapshot → fleet rollup → telemetry
snapshot → telemetry rollup → org snapshot → user snapshot.

## 3. Yêu cầu

- Docker 24+ và Docker Compose v2 (chỉ cần nhiêu đó để chạy hệ thống)
- Để build/test trên máy: JDK **17** (Gradle toolchain), dùng `./gradlew`; Python 3.12 cho test client
- Cổng trống: 8080 (app), 3000 (Grafana), 5432 (PostgreSQL)

## 4. Chạy từ máy trống (deploy)

```bash
git clone <repo> && cd b2b-intern
cp .env.example .env          # sửa mật khẩu/token nếu cần, .env không được commit
docker compose up -d --build
docker compose ps             # app healthy; client và jobs Exit 0 khi xong
curl -s localhost:8080/health/ready
```

Khi chạy, compose sẽ:

1. `postgres` khởi động. `app` chạy **Flyway** tạo toàn bộ schema và seed tham chiếu (V1–V20), không cần dump DB.
2. `client` đẩy 30 ngày bản tin (seed cố định) vào `/api/v1/events`, rồi thoát.
3. `jobs` (cùng image với app) build 2026-08-24 → 2026-09-22 cho cả J1 và J2, rồi thoát.
4. Grafana đọc `rpt.*` tại `http://localhost:3000` (mặc định `admin`/`admin`, đổi qua `.env`).

Dựng lại từ đầu: `docker compose down -v && docker compose up -d --build` (lệnh này xoá volume DB).

**Bàn giao DevOps:** image `b2b-intern-app` (Dockerfile ở gốc repo, chạy user không phải root), healthcheck
`/health/ready` (có kiểm DB), liveness `/health/live`. Biến bắt buộc: `DB_HOST`, `DB_PORT`, `DB_NAME`, `DB_USER`,
`DB_PASSWORD`. Secret đặt qua secret store, không nằm trong image. Schema do Flyway tạo khi app khởi động. Không
dùng `SPRING_FLYWAY_ENABLED=false` cho lần chạy đầu.

### Khi build lỗi mạng

| Triệu chứng | Cách xử lý |
|---|---|
| `./gradlew` trong Docker báo `Connect timed out` (mạng không có IPv4) | Build jar trên máy: `./gradlew bootJar -x test --offline`, build image chỉ với runtime stage của Dockerfile, rồi `docker compose up -d --no-build` |
| Lỗi TLS khi tải Gradle sau proxy công ty | Đặt CA nội bộ vào `certs/*.crt` (đã gitignore). Dockerfile tự import |
| Testcontainers không kết nối được (Cloudflare WARP) | `warp-cli disconnect` trong lúc chạy test |

## 5. Cấu hình

Xem `.env.example`. Các nhóm chính:

| Biến | Mặc định | Ý nghĩa |
|---|---|---|
| `DB_*` | `b2b_portal` / `postgres` | Kết nối PostgreSQL |
| `JOBS_RUN_FROM`, `JOBS_RUN_TO` | 2026-08-24 / 2026-09-22 | Dải ngày service `jobs` build |
| `JOBS_SCHEDULER_ENABLED` | `false` | Cron build D−1 lúc 02:00 `Asia/Ho_Chi_Minh` |
| `JOBS_REPLAY_ENABLED` | `false` | Bật `POST /internal/jobs/pipeline/replay` |
| `BACKFILL_TOKEN`, `ERROR_CASE_WRITE_TOKEN` | rỗng | Credential API ghi. Rỗng thì trả 401 (đóng). Hai giá trị phải khác nhau |
| `JOBS_LOCK_MAXIMUM`, `JOBS_LOCK_MINIMUM` | PT10M / PT30S | Lease ShedLock |
| `REPORT_API_TOKENS` | rỗng | Người gọi Report API J1/J2: `token:user_account_id,...`. Rỗng thì các route report trả 401 (đóng) |
| `ALERTS_EVALUATION_ENABLED` | `false` | Vòng đánh giá alert 15 phút (D1–D3, F1–F3). Dữ liệu demo là lịch sử nên F3 sẽ bắn ngay khi bật |

Chi tiết lease, retry, SLA: [docs/w4-tuesday.md](docs/w4-tuesday.md).

## 6. API

| Method | Endpoint | Mô tả |
|---|---|---|
| `GET` | `/health/live`, `/health/ready`, `/actuator/health` | Liveness (không cần DB) / readiness (cần DB) |
| `POST` | `/api/v1/events` | Ingest bản tin, idempotent theo `event_id` |
| `GET` | `/reports/fleet-overview?date&scope_path` | Fleet KPI một ngày, scope và các scope con được phép (J1) |
| `GET` | `/reports/fleet-trend?from&to&scope_path` | Chuỗi theo ngày của đúng một scope, tối đa 365 ngày (J1) |
| `GET` | `/reports/vehicles?date&scope_path[&unassigned_over&status&sort&cursor&limit]` | Danh sách xe, phân trang cursor; `sort` ∈ `vehicle_id`, `unassigned_days`, `-unassigned_days` (J1) |
| `GET` | `/reports/org-overview?date&scope_path` | Tổ chức có tenant gốc nằm trong scope (J1) |
| `GET` | `/reports/users?date&scope_path[&never_logged_in&role&cursor&limit]` | Tài khoản, chỉ `email_domain`, không tên/email (J1) |
| `GET` | `/_meta/freshness` | Độ tươi dữ liệu từng job: `OK`/`LATE`/`FAILING`/`NOT_RUN` |
| `GET` | `/reports/telemetry-overview?date=…&scope_path=…` | Telemetry một ngày/scope (J2) |
| `GET` | `/reports/error-cases?scope_path=…&component=…` | Action List (J2) |
| `PATCH` | `/error-cases/{id}` | Đổi trạng thái/assignee/note. Cần `Bearer ERROR_CASE_WRITE_TOKEN` + `Idempotency-Key` |
| `POST` | `/internal/jobs/pipeline/replay` | Chạy lại pipeline `{from,to}` (1–30 ngày). Cần `Bearer BACKFILL_TOKEN`, đang chạy thì trả 409 |
| `POST` | `/internal/jobs/{job}/backfill` | Backfill có audit và `Idempotency-Key`, tự mở rộng dải theo cascade (J2) |

Lỗi trả theo envelope chung, không lộ stack trace. Log JSON có `traceId`.

### Report API: xác thực và phạm vi

Mọi response J1 có dạng `{"data": ..., "meta": {"data_as_of", "generated_at", "revision", "next_cursor"}}`.
`data_as_of` là thời điểm build xong dữ liệu đang trả; `revision` là số lần ngày đó đã được build thành công.

Người gọi gửi `Authorization: Bearer <token>`; server tra `REPORT_API_TOKENS` ra `user_account_id` rồi đọc quyền
đang hiệu lực từ `authz.user_role_assignment`. Tham số `scope_path` chỉ được **thu hẹp** phạm vi:

Auth bảo vệ cả root và route con của `/reports`, `/action-list`, `/telemetry`, `/requests`. Hai API J2 cũ giữ mảng `snake_case`, yêu cầu `scope_path` (thiếu → 400). Telemetry `SELF_ONLY` tính từ snapshot thuộc đúng node và revision cao nhất, không trả số rollup gồm các node con. Không có DB thì fallback in-memory không phục vụ projection `SELF_ONLY`. Script demo dùng token đọc riêng; Grafana tiếp tục đọc PostgreSQL trực tiếp.

| scope_mode của quyền | Được hỏi | Dòng trả về |
|---|---|---|
| `SELF_AND_CHILDREN` trên N | N hoặc scope con của N | `scope_path <@ request` |
| `SELF_ONLY` trên N | đúng N | `scope_path = N` (không có scope con) |
| `GLOBAL` | mọi scope | `scope_path <@ request` |

| Mã | Khi nào |
|---|---|
| 401 | Thiếu token hoặc token lạ |
| 403 | Scope nằm ngoài quyền |
| 422 | Tham số sai, dải ngày quá 365 ngày, `sort` ngoài danh sách, cursor bị sửa hoặc dùng cho truy vấn khác |
| 503 | Truy vấn quá 5 giây (timeout) |

```bash
# Token demo cho user seed V15, chỉ dùng trên stack local.
export TOKEN_GLOBAL=demo-global TOKEN_REGION=demo-region TOKEN_BRANCH=demo-branch TOKEN_SELF=demo-self
export REPORT_API_TOKENS="$TOKEN_GLOBAL:7036,$TOKEN_REGION:7004,$TOKEN_BRANCH:7005,$TOKEN_SELF:7009"
curl -s -H "Authorization: Bearer $TOKEN_GLOBAL" "localhost:8080/reports/fleet-overview?date=2026-09-22&scope_path=vn"
curl -s -H "Authorization: Bearer $TOKEN_SELF" "localhost:8080/reports/vehicles?date=2026-09-22&scope_path=vn.xanh_ha_noi&limit=20"
curl -s -o /dev/null -w "%{http_code}\n" -H "Authorization: Bearer $TOKEN_BRANCH" \
  "localhost:8080/reports/fleet-overview?date=2026-09-22&scope_path=vn.xanh_ha_noi"            # 403
```

## 7. Dashboard và demo

Ba dashboard trong `grafana/provisioning/dashboards/`: **Fleet & Organization Overview** (J1, chọn được
ngày/scope), **Telemetry & Battery Health**, **Operations Error & Action List** (J2). SQL đối soát, số đúng của ngày
demo và kịch bản demo J1: [docs/demo-w4-sql.md](docs/demo-w4-sql.md).

## 8. Kiểm thử

```bash
./gradlew test                                   # unit + ArchUnit + integration PostgreSQL (cần Docker)
./gradlew test --tests "*GoldenTest"             # 30 ngày khớp ground truth
./gradlew test --tests "*VehicleRecreateIntegrationTest"
./gradlew test --tests "*IncidentReplayTest"     # precision/recall/MTTD -> build/alert-metrics.json
./gradlew test --tests "*ScopeAccessTest" --tests "*ScopeGrantIntegrationTest"
python3 -m unittest discover -s client-generator -p 'test_*.py' -v
```

Integration test dùng Testcontainers PostgreSQL thật, không dùng H2. Các nhóm chính: golden 30 ngày, chạy lại 3
lần không đổi số (`ReplayChecks`), xe xoá/tạo lại và cascade (decision 009), đối chiếu J1–J2
(`FleetTelemetryReconciliationTest`), hai replica tranh khóa (`ReportPipelineReplicaIntegrationTest`), lifecycle
error case. Stack hai replica: `compose.w4-test.yml`, xem [docs/w4-tuesday.md](docs/w4-tuesday.md).

## 9. Đảm bảo số liệu

- **Idempotent:** job J1 xoá rồi ghi lại cả ngày trong một transaction. J2 dùng upsert theo grain. Chạy lại 3 lần
  ra cùng kết quả (có test).
- **Một writer:** scheduler, one-shot runner và replay dùng chung khóa ShedLock `report-write-pipeline` (V19).
- **Lineage:** mỗi dòng `rpt.*` mang `job_run_id` của lần chạy đã ghi nó. `ops.job_run_log` lưu từng step.
- **Thiếu D−1:** job FAILED và báo ngày cần build trước, không tự điền 0.

## 10. Tài liệu

- Quyết định: [docs/decisions/](docs/decisions/) (004 contract chung, 006 scope_path/metric chung, 007 contract
  bản tin xe, 008 job Fleet, 009 cascade và xe xoá/tạo lại)
- Từ điển dữ liệu: [J1](docs/data-dictionary-j1.md), [J2](docs/data-dictionary-j2.md)
- Snapshot và rollup: [docs/snapshot-vs-rollup-j1.md](docs/snapshot-vs-rollup-j1.md)
- EXPLAIN và index: [docs/explain-w2-j1.md](docs/explain-w2-j1.md), [docs/explain-w3-j1.md](docs/explain-w3-j1.md),
  [docs/explain-w2.md](docs/explain-w2.md), [docs/explain-w3-j2.md](docs/explain-w3-j2.md)
- Alert: [docs/alerts/metrics.md](docs/alerts/metrics.md) (precision/recall/MTTD, giới hạn), runbook từng rule:
  [docs/runbooks/](docs/runbooks/README.md)
- Kế hoạch: [docs/plan-w4.md](docs/plan-w4.md). Benchmark: [bench/README.md](bench/README.md)

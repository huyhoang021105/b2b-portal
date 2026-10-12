# Grafana b2b-report trên UAT

Grafana là FE `b2b-report-frontend`; Dockerfile, CI, deploy, ALB/domain do DevOps quản lý.
Provisioning giữ tại `grafana/provisioning`, datasource UID `PostgreSQL-B2B`, chỉ dùng plugin có sẵn.
Ba dashboard và biến dùng SELECT với schema `rpt.*`, `ops.*`; không có nút ghi lifecycle/backfill.
Dashboard không cho sửa/lưu trên UI (`editable: false`, `allowUiUpdates: false`); sửa JSON qua Git.
`disableDeletion: true` giữ dashboard trong Grafana DB khi file provisioning bị bỏ; xóa có chủ đích cần quy trình riêng.

## Kết nối DB và quyền

DevOps truyền các biến sau **cho Grafana**, trỏ vào database riêng của b2b-report trên RDS:

| Biến | UAT |
| --- | --- |
| `DB_HOST` | Endpoint RDS |
| `DB_PORT` | `5432` |
| `DB_NAME` | Database của b2b-report |
| `DB_USER` | User DB riêng chỉ đọc, ví dụ `grafana_readonly` |
| `DB_PASSWORD` | Secret của user chỉ đọc |
| `DB_SSLMODE` | `require` (bắt buộc SSL) |

`require` mã hóa kết nối; nếu cần xác thực CA/hostname, DevOps cấu hình CA RDS và `verify-full`.
Password dùng `$DB_PASSWORD` trong provisioning để giữ nguyên ký tự `$` trong secret.
Compose local và stack rehearsal đặt host `postgres`, port `5432`, SSL `disable`.
Port này là port trong mạng container, không phải port PostgreSQL được publish trên host.

Admin cấp role chỉ đọc ngoài Flyway, trong đúng database report. Ví dụ sau giả định
user tạo bảng/migration là `b2b_report` và role `grafana_readonly` đã được admin tạo:

```sql
-- GRANT CONNECT ON DATABASE <database_report> TO grafana_readonly;
GRANT USAGE ON SCHEMA rpt, ops TO grafana_readonly;
GRANT SELECT ON ALL TABLES IN SCHEMA rpt, ops TO grafana_readonly;
ALTER DEFAULT PRIVILEGES FOR ROLE b2b_report IN SCHEMA rpt, ops
    GRANT SELECT ON TABLES TO grafana_readonly;
```

Cần CONNECT vào database; quyền mặc định trên `public` phải cho phép dùng type `ltree`.
Nếu bảng do role khác tạo, admin đặt default privileges cho đúng role đó.
Không dùng user migration/app cho Grafana; không cấp INSERT/UPDATE/DELETE/CREATE hoặc quyền ghi kế thừa.
Grafana không tự chặn SQL ghi: quyền DB là ranh giới chỉ đọc.

## Đề xuất scheduler và nguồn dữ liệu để team chốt

Sau seed và nghiệm thu, bật trên **backend** bằng:

```text
JOBS_SCHEDULER_ENABLED=true
JOBS_SCHEDULER_CRON=0 0 2 * * *
JOBS_SCHEDULER_ZONE=Asia/Ho_Chi_Minh
```

Cron 02:00 +07 build D−1; bật cờ này cũng bật scheduler rebuild telemetry muộn.
Scheduler không tạo event và không tự lấp toàn bộ cửa sổ lịch sử. Không đổi mặc định `false` trong Git.
Hiện chưa có luồng tự lấy dữ liệu từ b2b-portal-app; dữ liệu demo được gửi vào API UAT.
Đề xuất seed bằng `bench/demo_w4.py` (đường dẫn đúng, D mặc định là hôm qua +07),
chạy lần lượt baseline/correction/replay/lifecycle/backfill theo `bench/README-w4-grafana.md`.
Trong rehearsal correction, tạm tắt scheduler để job tự động không tranh khóa/chạy trước bước review;
seed/backfill thủ công vẫn hoạt động, bật lại sau rehearsal.
Dùng run-id riêng và vehicle-id dành cho demo, tránh trộn với dữ liệu đang được người khác nghiệm thu.
Nếu cần 30 ngày, `client-generator/client_generator.py --mode push --days 30 --url <API_UAT>/api/v1/events`
dùng cửa sổ cố định 24/08–22/09/2026; phải backfill đúng khoảng đó sau ingest, không chờ cron D−1.
Chọn `day`/`scope` trong Grafana theo fixture; request metrics theo ngày gửi HTTP thực tế,
telemetry/fleet theo ngày đo, Error Case là trạng thái hiện tại (không phải as-of ngày chọn).

## Đề xuất đăng nhập và secrets để team chốt

Đề xuất UAT yêu cầu đăng nhập: `GF_AUTH_ANONYMOUS_ENABLED=false`,
`GF_USERS_ALLOW_SIGN_UP=false`, tài khoản Viewer cho người xem và một admin do DevOps giữ.
Local rehearsal vẫn anonymous Viewer. Nếu team chọn anonymous cho buổi demo qua VPN thì đặt role Viewer;
đây là quyết định UAT, chưa được áp dụng lên hạ tầng bởi thay đổi này.

Cần demo lifecycle/backfill: DevOps đặt `BACKFILL_TOKEN` và `ERROR_CASE_WRITE_TOKEN`
vào Secrets Manager, inject **chỉ backend** và bật `JOBS_REPLAY_ENABLED=true` cho backfill thủ công.
Không đưa hai token vào Grafana/FE, dashboard JSON, URL, Git hoặc log.
Credential DB Grafana và mật khẩu admin Grafana cũng do DevOps quản lý bằng secret.

## Monitoring Prometheus và Loki

Backend expose `/actuator/prometheus` cùng `health,info`, dùng Micrometer registry theo BOM Spring Boot.
DevOps cấu hình Prometheus scrape backend qua service nội bộ, path `/actuator/prometheus`;
endpoint hiện không yêu cầu report token, cần giữ route monitoring trong mạng nội bộ khi cấu hình ingress.

`grafana/provisioning/datasources/monitoring.yaml` khai báo hai datasource proxy:
`b2b-report-prometheus` → `http://b2b-report-prometheus:9090`,
`b2b-report-loki` → `http://b2b-report-loki:3100`. Grafana phải resolve và truy cập được hai service này.
DevOps triển khai Prometheus, Loki và agent đẩy log; thêm datasource không tự cấu hình scrape hoặc thu log.
Compose hiện không chạy hai service monitoring này.

JSON vận hành đặt trong `grafana/provisioning/operations-dashboards`, provider riêng đưa vào folder
`B2B Operations`; ba dashboard báo cáo giữ folder `B2B Portal`. Chưa thêm dashboard vận hành cụ thể.
Image/volume Grafana cần chứa toàn bộ `grafana/provisioning`, gồm cả thư mục mới.

Tài liệu tham khảo: [provisioning](https://grafana.com/docs/grafana/latest/administration/provisioning/),
[PostgreSQL datasource](https://grafana.com/docs/grafana/latest/datasources/postgres/configure/).

## Kiểm chứng local 09/10/2026

Trên develop `8b556de`, `DashboardScopeIntegrationTest` pass trên PostgreSQL 15 thật:
16 panel + 6 query biến chạy bằng role chỉ đọc; INSERT/UPDATE/DELETE/CREATE bị từ chối;
SELECT bảng mới được cấp qua default privileges. Local chạy với `TESTCONTAINERS_RYUK_DISABLED=true`
vì Ryuk không kết nối được; container/network test được đóng bằng try-with-resources.
Smoke test Grafana OSS 10.4.0 riêng pass cả `disable` và `require`; `pg_stat_ssl` xác nhận SSL ở chế độ require,
password có `$` hoạt động, 22 query chạy qua datasource, API lưu dashboard và SQL ghi bị từ chối.
Bỏ file JSON vẫn giữ dashboard trong Grafana DB. Containers/network smoke test đã được dọn; chưa kiểm chứng trên RDS UAT.

# Thứ Ba tuần 4 — Scheduler và Error Case

## Phần triển khai

- Scheduler build D−1 lúc 02:00 theo `Asia/Ho_Chi_Minh`; retry mỗi 10 giây trong 30 phút khi tranh khóa/lỗi. Dừng retry nếu replica khác đã ghi run `SUCCESS` của ngày đó.
- Scheduler, one-shot runner và replay dùng chung khóa `report-write-pipeline`, provider JDBC lấy giờ DB, bảng `ops.shedlock` ở V19. Bean job được đăng ký khi bật một trong ba entry point.
- Pipeline chạy ngày tăng dần: refresh dimension một lần, Vehicle → Fleet → Telemetry snapshot → Telemetry rollup → Org → User. Log root và từng step giữ riêng; lineage dùng run ID của step.
- Consumer `ops.error` ghi raw event, event ledger, case và audit trong cùng transaction. ACK chỉ sau commit; cùng event ID không tăng count hoặc reopen lần nữa. Event mới reopen ca đóng, giữ ID/count/first seen/người xử lý/ghi chú và tính lại SLA từ thời điểm nhận thực tế của server.
- PATCH lifecycle, assignee và note có quyền riêng, audit before/after và idempotency ledger. No-op không sinh audit; cùng request ID/body trả kết quả đã lưu, kể cả khi case đã thay đổi sau đó; khác body trả 409.
- V20 bổ sung tenant, event ledger, audit và command ledger. Các migration đã có được giữ nguyên.
- Action List Grafana loại `RESOLVED` và `WONT_FIX` khỏi số ca mở, thêm assignee và due_at.

## Cấu hình

Các key mới nằm trong `.env.example`; `application.yml` đọc trực tiếp. Credential rỗng từ chối write bằng 401. Hai credential phải khác nhau; credential hợp lệ nhưng sai capability trả 403. Actor do server xác định, không lấy từ JSON của client.

| Key | Mặc định | Ý nghĩa |
|---|---|---|
| `ERROR_CASE_WRITE_TOKEN` | rỗng | Secret cho PATCH case |
| `BACKFILL_TOKEN` | rỗng | Secret cho replay vận hành |
| `OUTBOX_RETRY_LIMIT` | 3 | Chỉ xử lý Outbox `FAILED` với `retry_count > limit` |
| `ERROR_CASE_SLA_P1_HOURS`, `ERROR_CASE_SLA_P2_HOURS`, `ERROR_CASE_SLA_P3_HOURS` | 4/24/72 | Giờ làm việc theo severity |
| `JOBS_SCHEDULER_ENABLED`, `JOBS_REPLAY_ENABLED` | false | Bật entry point tương ứng |
| `JOBS_SCHEDULER_CRON`, `JOBS_SCHEDULER_ZONE` | 02:00 / Asia/Ho_Chi_Minh | Lịch build D−1 |
| `JOBS_SCHEDULER_RETRY_WINDOW`, `JOBS_SCHEDULER_RETRY_DELAY` | PT30M / PT10S | Cửa sổ và nhịp retry |
| `JOBS_LOCK_MAXIMUM`, `JOBS_LOCK_MINIMUM` | PT10M / PT30S | Lease tối đa, thời gian giữ tối thiểu từ lúc lấy khóa |

Calendar cấu hình dưới `error-cases.sla.calendars`: tenant scope, timezone, working-days, windows và holidays. Fixture VN dùng thứ Hai–Sáu, 09:00–12:00 và 13:00–17:00, không có ngày lễ. Tenant con kế thừa calendar của ancestor gần nhất theo ranh giới nhãn; thêm calendar riêng khi triển khai tenant khác. Thiếu calendar khiến ingest rollback, không áp dụng ngầm lịch VN.

Outbox cần payload `source=OUTBOX_EVENT`, `status=FAILED`, `retry_count` nguyên không âm. Thiếu status/count hoặc chưa vượt trần vẫn lưu raw/ledger `IGNORED`, không tạo case. Generator demo/bench đã bổ sung FAILED/count=4 cho trần fixture mặc định 3; nếu đổi trần, cần đổi fixture tương ứng.

## API vận hành

`PATCH /error-cases/{id}` cần `Authorization: Bearer ...` và `Idempotency-Key` UUID. `status` bắt buộc; assignee/note vắng mặt giữ nguyên, `null` xóa giá trị. Transition sai hoặc key trùng khác body trả 409; case không tồn tại trả 404; input/header không hợp lệ trả 422. Audit lỗi rollback cả trạng thái và command ledger.

```json
{"status":"ACKNOWLEDGED","assignee_user_id":"oncall","resolution_note":"Đang kiểm tra"}
```

`POST /internal/jobs/pipeline/replay` nhận `{"from":"2026-09-22","to":"2026-09-22"}` và credential BACKFILL; giới hạn 1–30 ngày, tranh khóa trả 409, job bean tắt trả 503. Đây là entry point để kiểm thử/chạy lại pipeline. API backfill có operation audit, idempotency/resume, kiểm tra D−1/cascade và telemetry revision bất biến thuộc bước tiếp theo.

## Lease và phục hồi

Lease khởi đầu 10 phút, giữ tối thiểu 30 giây. Pipeline dùng budget bằng nửa lease, đo bằng monotonic clock và kiểm tra trước mỗi step; hết budget trả lỗi, ghi root FAILED và không mở thêm step. Runtime root được ghi trong `ops.job_run_log.duration_ms` và log `duration_ms`; lấy số liệu workload thật để điều chỉnh lease/chunk.

Budget giữa các step không hủy transaction đang chạy. Một step dài vẫn có thể vượt lease; chưa có fencing/lease renewal. Cần đo worst-case và giới hạn step/chunk trước workload lớn. Không coi smoke fixture nhỏ là bằng chứng runtime của backfill 30 ngày.

Kill-smoke giữ owner ở step đầu bằng DB lock, kill đúng container test, xác minh peer nhận 409 trước khi hết lease, chạy lại thành công sau khi hết lease và owner restart trở lại ready. Run bị kill vẫn `RUNNING`, không biến thành SUCCESS giả. Đối soát/đánh dấu abandoned run, kill tại 40% transaction và outage benchmark đầy đủ còn ở bước recovery tiếp theo.

## Chạy Compose riêng

```bash
docker compose -p b2b-w4-test -f compose.w4-test.yml config --quiet
docker compose -p b2b-w4-test -f compose.w4-test.yml up -d --build --scale app=2
docker compose -p b2b-w4-test -f compose.w4-test.yml ps
docker compose -p b2b-w4-test -f compose.w4-test.yml port --index 1 app 8080
docker compose -p b2b-w4-test -f compose.w4-test.yml port --index 2 app 8080
```

Stack có DB/volume riêng, không `container_name`, host port ngẫu nhiên. Subnet fixture `169.254.103.0/24` có thể đổi bằng `W4_TEST_SUBNET`. Đặt hai token qua môi trường/secret store để gọi API ghi. Flyway cần bật để tạo V19–V20; mặc định của stack test bật, không kế thừa `SPRING_FLYWAY_ENABLED=false` từ env mẫu.

Client tùy chọn, mỗi replica có ID/manifest/result riêng:

```bash
export W4_CLIENT_UID="$(id -u)" W4_CLIENT_GID="$(id -g)"
export BENCH_RUN_ID="w4-$(date +%s)"
docker compose -p b2b-w4-test -f compose.w4-test.yml --profile bench up --build --scale app=2 --scale client=3
```

Sau khi lưu artifact, dọn đúng project test bằng `docker compose -p b2b-w4-test -f compose.w4-test.yml --profile bench down -v`. Lệnh này xóa volume của project test.

## Kiểm thử và CI

```bash
./gradlew test --no-daemon --console=plain
python3 -m unittest discover -s client-generator -p 'test_*.py' -v
```

Các test PostgreSQL chấp nhận `W4_TEST_NETWORK` nếu môi trường cần network riêng. Ví dụ chạy local khi bridge mặc định xung đột route:

```bash
docker network create --subnet 169.254.102.0/24 b2b-w4-tuesday-test
TESTCONTAINERS_RYUK_DISABLED=true W4_TEST_NETWORK=b2b-w4-tuesday-test ./gradlew test --offline --no-daemon --console=plain
docker network rm b2b-w4-tuesday-test
```

`ErrorCaseOperationsIntegrationTest` kiểm tra transaction/dedup/reopen/audit rollback/concurrency/Outbox. `ReportPipelineReplicaIntegrationTest` khởi động hai JVM app trong hai container thực và test HTTP, tranh khóa, kill/lease expiry/restart. `ReportPipelineOperationsTest` kiểm tra retry budget, peer completion, lock release, pipeline budget và credential rỗng. Unit/ArchUnit và các golden/reconciliation PostgreSQL hiện có tiếp tục chạy cùng suite.

`.gitlab-ci.yml` chạy Java + PostgreSQL/Testcontainers và Python, giữ JUnit/report khi fail. Runner cần hỗ trợ Docker-in-Docker privileged và truy cập registry/dependency. Cấu hình CI được thêm nhưng chưa có run trên GitLab khi chưa push.

Kiểm chứng local: suite đầy đủ qua 163 test; vòng kiểm tra các chỉnh sửa cuối qua 28 test (bootstrap, ArchUnit, operations, Error Case PostgreSQL và hai replica), Python qua 5 test. Fixture demo/bench Outbox đều đạt điều kiện vượt trần. Compose config hợp lệ, hai app ready và request ghi thiếu token đều trả 401; smoke dùng bootJar mới đóng gói trên runtime image đã cache, chưa chạy lại build Dockerfile từ đầu. Stack smoke được dọn sau kiểm tra.

## Chia review

Thay đổi của cả ngày lớn hơn 400 dòng; không gộp thành một MR. Chia thành sáu patch tuần tự, mỗi phần compile cả code và test với những phần trước:

| Thứ tự | Phạm vi | Dòng thay đổi |
|---|---|---|
| 1 | Domain, SLA, schema V19–V20 và test SLA | 260 |
| 2 | Ports/service, PostgreSQL command/audit và read DTO | 174 |
| 3 | Consumer, quyền/PATCH, bootstrap/config và generator | 319 |
| 4 | Pipeline, provider, scheduler, replay và one-shot wiring | 252 |
| 5 | Unit operations và integration PostgreSQL/hai replica | 387 |
| 6 | Compose, CI, Grafana, env, network test và hướng dẫn | Dưới 400 |

Tổng tính additions + deletions, gồm test/config/docs. Các patch chưa tạo commit. Kiểm tra lại diff so với base của từng MR sau khi tích hợp; nếu phát sinh thay đổi vượt 400 dòng thì tách tiếp.

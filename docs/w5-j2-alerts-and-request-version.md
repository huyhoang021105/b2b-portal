# J2 Request version và alert tuần 5

Request hourly/top-errors đọc grant, raw rows và ledger trong cùng transaction REPEATABLE READ. `meta.revision` cộng version các ngày +07 trong cửa sổ nửa mở; `data_as_of` là watermark ghi ledger trong transaction đã commit (không phải giờ HTTP, và có thể sớm hơn thời điểm commit thật). Khoảng chưa từng có dữ liệu giữ metadata null. Hai API dùng Redis chung với Telemetry/Fleet, kiểm tra quyền trước mỗi cache hit, key gồm scope/mode/range/filter/limit/version. Redis lỗi đọc PostgreSQL; rollback không đổi key.

V26 dùng statement transition tables: INSERT/UPDATE/DELETE vào parent hoặc các partition hiện có tăng version theo ngày bị tác động; UPDATE chuyển ngày tăng cả ngày cũ/mới. TRUNCATE giữ ledger và tăng version trước khi dữ liệu bị xóa. Đây là counter opaque, không phải số row. Writer mới phải ghi qua `ops.request_log`. Nếu tạo partition mới và ghi trực tiếp vào nó, gọi `SELECT ops.install_request_revision_triggers('ops.<partition>'::regclass)` trong transaction tạo partition. Trigger chạy bằng quyền của writer: loader phải có INSERT/UPDATE trên ledger (hoặc dùng role backend hiện có); không xóa ledger hay tự gán version. Backend vẫn chưa tự thu request vào bảng này; seed Job UAT là dữ liệu demo, Prometheus là nguồn metrics HTTP riêng.

Bốn rule dùng chung `PostgresAlertStore`, evaluator/history V25 và ShedLock `alert-evaluation`. Scheduler chỉ bật khi `alerts.evaluation.enabled=true`, mặc định tắt để dữ liệu lịch sử không bị đánh giá như dữ liệu hôm nay. Window J2 tối đa 31 ngày; request tối đa 1.000 nhóm hour/component/route mỗi scope/window, 1.000 scopes, 10.000 case; vượt cap báo lỗi và tick sau retry, không lấy kết quả bị truncate. Các nhóm J1, J2 và freshness được bắt lỗi riêng.

| Rule | Điều kiện / sample | Fire / recovery / cooldown |
|---|---|---|
| R1_REQUEST_ERROR_RATE | ≥5% error, ≥100 request/hour | 2 quan sát đủ mẫu / 2 OK / 1 giờ |
| R2_REQUEST_P95 | p95 raw >500ms, ≥100 request/hour | 2 quan sát đủ mẫu / 2 OK / 1 giờ |
| C1_P1_CASE_OVERDUE | P1 active, due_at < now | 1 / 1 / 0; dedup case ID, tick giờ |
| T1_TELEMETRY_MISSING | ≥20% MISSING, ≥20 xe, Fleet/Telemetry đã build | 2 ngày / 1 OK / 1 ngày |

LOW_SAMPLE/ABSENT không đóng alert và không tăng streak. Hai quan sát đủ mẫu có thể cách nhau qua giờ thiếu mẫu; đây chưa phải cam kết hai giờ lịch liền nhau. T1 phân biệt MISSING với PARTIAL/NO_DATA; latest revision được chọn trước scope. C1 đọc cả case đã đóng/đổi severity để đóng alert đang mở. Không cung cấp API công khai cho alert, không trả dữ liệu đa tenant qua API người dùng.

Mỗi tick đọc lại window để sửa quan sát cùng mốc; bucket request đã bị xóa được thay bằng ABSENT. Correction cũ hơn lookback cần operator replay. Chạy bằng DB credential backend có quyền trên store, chỉ trên môi trường được giao:

```bash
java -jar app.jar --spring.main.web-application-type=none --jobs.run.exit=true \
  --alerts.j2.replay.from=2026-09-21 --alerts.j2.replay.to=2026-09-22 \
  --alerts.j2.replay.now=2026-09-23T00:00:00Z
```

Runbook từng rule ở `docs/runbooks/`. Không bật scheduler, seed hoặc replay UAT tự động từ MR này.

Kiểm thử `J2Week5AlertAndRequestIntegrationTest` chạy reader, conditions, evaluator và store PostgreSQL thật: version/rollback/direct partition, cache hai route, quyền bị thu hồi, raw p95, tick case, persistence/restart, concurrent dedup, recovery và correction. Fixture `src/test/resources/alerts/j2-incidents.csv` đi qua production conditions/evaluator/store và ghi `build/j2-alert-quality.json`; số đo là replay tổng hợp, chưa phải độ chính xác vận hành UAT.

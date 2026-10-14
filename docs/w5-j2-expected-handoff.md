# Nghiệm thu J2 Expected tuần 5

Phần code/bằng chứng J2 được chốt trong hai MR nối tiếp: MR 107 (Request version/cache + bốn alert), MR Telemetry export/benchmark (MV + Parquet + nghiệm thu), cùng target develop. Merge MR 107 trước; nhánh sau kế thừa MR 107 nên diff so với develop bao gồm phần trước cho đến khi merge. V26/V27 theo allocation J2 trong contract dataset chung, không sửa migration đã merge. Không triển khai Strong hoặc frontend riêng.

| DoD | Bằng chứng |
|---|---|
| W5-01 API Request/Action List/Telemetry | HTTP integration tests, PostgreSQL raw/golden, NULL/empty, bounds/timeout; Request V26, Action List/Telemetry ledger V24 |
| W5-02 Auth/scope | HTTP bearer và ScopeGrant/PermissionChecker; SELF_ONLY/subtree/GLOBAL; grant revocation trước cache; export/PATCH không biến quyền đọc thành quyền ghi |
| W5-03 Cursor/sort/CSV | Action List query/export tests, Telemetry HTTP paging BIGINT, filter fingerprint, 422/cap/escaping; cursor gắn snapshot version |
| W5-04 PATCH | Action List write/version tests: row lock, permission/scope, audit/rollback, actor server, no-op/idempotent/concurrent conflict |
| W5-05 ≥2 cache API | Telemetry daily/vehicles + Request hourly/top-errors dùng ReportCache/Redis chung; source ledger/lifecycle key, corrupt/miss, commit/rollback, Redis outage/recovery |
| W5-06 MV | TelemetryProjectionExportIntegrationTest: raw = MV, hai owner scopes, vector/own version, commit/rollback và concurrent correction snapshot; stale → raw |
| W5-07 Bốn alert | Production reader + shared PostgresAlertStore/evaluator/scheduler; durable history, concurrent dedup, restart/recovery/correction; P1 tick vẫn chạy khi metrics lỗi; bốn runbook |
| W5-08 Chất lượng | CSV labelled replay qua production conditions/evaluator/store: TP=6, FP=1, FN=0; recall 100%, precision 85,7%; per-rule/MTTD trong docs/alerts/j2-metrics.md và bench/result-alert-w5-j2.json |
| W5-09 Parquet | Hai projection Telemetry, scope/mode/version/lineage/checksum; DuckDB reader riêng xác nhận schema/BIGINT/NULL/count/value; dictionary J2 |
| W5-10 Benchmark ingest | benchmarkJ2Week5: PostgreSQL/Redis riêng, HTTP A/B/C, client ingest + writer snapshot, cold/warm, active/closed, outage/recovery, hashes và reconcile trong bench/result-w5-j2.json |
| W5-11 Regression | Full suite + bootJar, PostgreSQL/Redis thật, ArchUnit, W4 replay/backfill/lifecycle/revision/golden/Grafana; số test/CI ghi trong MR |

`bench/result-w5.json` giữ toàn bộ số J1, bổ sung tham chiếu artifact J2 riêng; không dùng số Fleet của J1 làm kết quả Telemetry của J2. Lệnh và điều kiện đo ở `bench/README-w5-j2.md`. Số đo thực trên một máy, không cam kết capacity UAT. Cold chỉ có một request; warm/active 60 request mỗi phase với 20 warmup; A/B/C chạy tuần tự, không có confidence interval.

Demo 10 phút: API scope/cursor/CSV/PATCH (2 phút), cache và Redis fallback bằng artifact (2), bốn rule/runbook/recall và FP batch 02:00 (2), Parquet/manifest/SQL (2), A/B/C ingest và regression (2). Outage/load dài đã chạy trước trên stack riêng; không pause/reset stack demo trong buổi demo.

Điểm còn cần nghiệm thu môi trường thật: nguồn request production UAT chưa được xác nhận (seed Job là demo, không phải collector HTTP); scheduler/alert/MV vẫn mặc định tắt; quyền ghi Action List và grant caller export phải do môi trường cấp; xem dashboard/metrics trên Grafana 13.0.2 UAT và benchmark traffic thật cần quyền truy cập môi trường. Không tự deploy UAT, bật cron, backfill nối lịch sử hoặc merge từ hai MR này.

Giới hạn kỹ thuật đã báo: batch 02:00 gây FP p95; LOW_SAMPLE không reset streak nên hai quan sát đủ mẫu có thể cách nhau; correction ngoài lookback cần replay; store J1 bỏ qua quan sát cùng signal nên detail cùng mốc có thể giữ số cũ; MV refresh toàn history có chi phí, nguồn đổi liên tục có thể chỉ dùng raw; Parquet là projection scoped API, không dump raw revision/history hay mọi row ancestor. Các mục này không được trình bày như phần Strong đã đạt.

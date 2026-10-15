# Grafana UAT: report theo ngày, monitoring và request demo

## Report và No data

Fleet trend dùng 30 ngày kết thúc tại `$day`, exact scope đã chọn. Panel `trend` (đường)
lấy trục X là epoch ms của ngày, nên time picker không cắt dữ liệu. Mọi panel Fleet lọc theo `$day`,
nên dashboard Fleet ẩn time picker; chọn ngày bằng biến "Ngày báo cáo".
Hai dashboard J2 dùng time picker (+07), bỏ biến ngày riêng; xem
`docs/w5-j2-grafana-time-scope.md` về snapshot ngày, Action List và so sánh tenant.
Tỷ lệ yêu cầu lỗi giữ SQL NULL khi denominator=0 và hiển thị `Không có dữ liệu`;
có request nhưng không lỗi mới là 0%. Không dùng COALESCE để giả tỷ lệ khỏe mạnh.
Hai dashboard J2 dùng [Time series](https://grafana.com/docs/grafana/latest/visualizations/panels-visualizations/visualizations/time-series/),
marker và bucket thiếu mẫu NULL; request tự chọn độ phân giải từ 1 giờ theo khoảng chọn.
Backend bật [HTTP percentile histogram](https://docs.spring.io/spring-boot/reference/actuator/metrics.html)
để Prometheus tính p95; không dùng max/average latency thay cho percentile.
Hai compose local đã pin Grafana 13.0.2; stack demo đang chạy không được restart bởi task này.

## Dashboard vận hành

JSON đã có trên develop: `grafana/provisioning/operations-dashboards/b2b-report-operations.json`.
Folder `B2B Operations`, UID `b2b-report-operations`. Nếu folder trống, DevOps kiểm tra
image/volume có cả provider `dashboards/monitoring.yaml` và sibling JSON operations;
xem log provisioning, rồi build/deploy image đúng commit. Không tạo dashboard trùng UID.
Tham số labels, histogram và Loki xem README trong thư mục operations-dashboards.

## Nguồn request thật

Hiện production ingest chỉ ghi `ops.ingest_event`; backend không có writer/collector
cho `ops.request_log`. Prometheus HTTP counters/histogram cũng không ghi bảng này.
Chưa có nguồn UAT thật hoặc ngày bàn giao được xác nhận. Cần chốt portal/backend/gateway
collector, tenant mapping, route template, outcome/duration và transaction versioning
với team; không tự biến traffic backend thành request portal bằng cách gán tenant giả.

Đối soát thông tin “có request ngày 11/10” bằng datasource/database đang query:
`SELECT current_database(), current_user;` và
`SELECT count(*), min(occurred_at), max(occurred_at) FROM ops.request_log;`.
Ba panel request nghiệp vụ đọc trực tiếp bảng này; bảng rỗng thì không có request để vẽ.

## Demo tạm thời bằng Job nội bộ

Đề xuất nạp synthetic vào cửa sổ đã nghiệm thu **24/08–22/09/2026**, theo tenant
`vn.xanh_ha_noi` và các node con đã tồn tại trong `rpt.dim_tenant`.
Script `bench/seed_request_log_demo.sql`: 480 request/ngày/node (20/giờ), 30 ngày;
SUCCESS/4xx/5xx/TIMEOUT, spike 02:00, percentile có mẫu. Component `demo-request-log`,
correlation `j2-uat-request-demo-v1`, message ghi rõ SYNTHETIC; UUID xác định để rerun
không tạo duplicate, advisory lock serialize các Job cùng script. Không update/delete
dữ liệu hiện có, không thay vehicle/telemetry/case, không bật scheduler/backfill.
Các panel đọc raw request nên seed xong không cần chạy rollup cho dashboard này.

DevOps dùng image `postgres:15-alpine`, mount SQL bằng ConfigMap vào Job một lần.
Inject `PGHOST/PGPORT/PGDATABASE/PGUSER/PGPASSWORD/PGSSLMODE` từ cấu hình/secret backend
(role có INSERT `ops.request_log`, SELECT `rpt.dim_tenant`; không dùng Grafana read-only).
Không đưa password vào command/ConfigMap/Git/log. Command của container:

```sh
psql -X -v ON_ERROR_STOP=1 \
  -v from_date=2026-08-24 -v to_date=2026-09-22 \
  -v scope_path=vn.xanh_ha_noi -f /seed/seed_request_log_demo.sql
```

Đặt Job `backoffLimit: 0`, `activeDeadlineSeconds: 120`; retry chủ động an toàn.
Script mặc định cùng cửa sổ trên, từ chối range ngoài 1–31 ngày, scope không có
hoặc tổng volume lớn hơn 200.000 request.
Scope ít xe vẫn sinh cùng lượng request/node: đây là request demo, không phải vehicle event.
Khi có nguồn thật, team phải tách/loại dataset demo bằng correlation marker đã chốt;
script không tự xóa dữ liệu UAT. Backend có Request cache/V26 cần trigger ledger
cùng transaction seed; ghi qua parent và cấp quyền ledger theo runbook V26.

Sau Job: đối soát count/distinct request_id theo marker, chọn time picker chứa 22/09/2026,
scope đúng và xem tỷ lệ lỗi/latency/spike. Không có request giữ NULL, không giả tỷ lệ 0%.
Backend/Grafana deploy và Job UAT do DevOps thực hiện; chưa chạy trên RDS trong task này.

Kiểm thử local: PostgreSQL 15 + Grafana 13.0.2 + Prometheus 3.5.0 + Loki 3.5.0
trên stack riêng; browser xác nhận ba dashboard với time picker Last 1 hour,
Ops ngày không có request hiện No data. API datasource xác nhận category/string
và đủ 30 ngày/24 giờ; HTTP p95 có bucket thật, Loki parse ERROR từ JSON không có
level stream label. Script seed tạo 43.200 dòng cho 3 node trong fixture và rerun
không thêm duplicate; request có sẵn vẫn nguyên vẹn. UAT cần DevOps triển khai rồi nghiệm thu lại.

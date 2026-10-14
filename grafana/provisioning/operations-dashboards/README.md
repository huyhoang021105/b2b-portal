# Dashboard vận hành

Đặt JSON cho metrics Prometheus và logs Loki trong thư mục này.
Provider `b2b-operations-dashboards` đưa chúng vào folder Grafana `B2B Operations`.
UID datasource: `b2b-report-prometheus` và `b2b-report-loki`.
Giữ `editable: false` trong JSON; cập nhật dashboard qua Git.

Ba dashboard báo cáo nghiệp vụ vẫn ở `../dashboards`, folder `B2B Portal`.
Dashboard `b2b-report-operations.json` (UID `b2b-report-operations`) đã có request/s,
5xx, HTTP p95, heap JVM, CPU/GC, Hikari và WARN/ERROR theo thời gian.
Nếu folder UAT trống, kiểm tra image/volume chứa **toàn bộ** `grafana/provisioning`,
gồm provider `dashboards/monitoring.yaml` và sibling `operations-dashboards/*.json`.
Không chỉ copy ba JSON trong `dashboards`. Refresh/redeploy image do DevOps thực hiện.

Prometheus phải gắn label `app=b2b-report-backend` cho target backend và
`app=b2b-report-frontend` cho target Grafana. HTTP p95 cần series
`http_server_requests_seconds_bucket` (backend bật percentiles-histogram).
Chờ ít nhất hai scrape sau traffic; p95 là xấp xỉ histogram, đơn vị giây.
Không có HTTP traffic thì tỷ lệ 5xx/p95 chưa xác định, không phải 0.

Loki cần label `app=b2b-report-backend` và dòng log JSON có field `level`.
Query parse field thành `severity` tại lúc đọc, không yêu cầu level là stream label.
Không có stream/log chưa chứng minh rằng ứng dụng không có lỗi; kiểm tra collector.
Dashboard monitoring dùng time picker thực tế, độc lập biến ngày của report nghiệp vụ.

# Dashboard vận hành

Đặt JSON cho metrics Prometheus và logs Loki trong thư mục này.
Provider `b2b-operations-dashboards` đưa chúng vào folder Grafana `B2B Operations`.
UID datasource: `b2b-report-prometheus` và `b2b-report-loki`.
Giữ `editable: false` trong JSON; cập nhật dashboard qua Git.

Ba dashboard báo cáo nghiệp vụ vẫn ở `../dashboards`, folder `B2B Portal`.
Thư mục này hiện chưa có dashboard vận hành; provider chỉ chuẩn bị vị trí provisioning.

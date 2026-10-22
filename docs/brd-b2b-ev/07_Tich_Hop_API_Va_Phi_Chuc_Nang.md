# Tích hợp, API và yêu cầu phi chức năng

Phiên bản: 1.0 · Ngày: 22/10/2026 · Trạng thái: Dự thảo đầy đủ để thẩm định nghiệp vụ

## 1. Danh mục tích hợp và hệ thống chủ dữ liệu

| Nguồn / đích | Dữ liệu | Trạng thái / trách nhiệm |
| --- | --- | --- |
| Identity/authz | organization, tenant, user, membership, role/grant | Schema có; phải xác định dịch vụ chủ dữ liệu, SSO production là ĐX |
| Master xe/OneProfile | xe, tài xế, owner/holder/manager, sync | DL/schema có; không tự suy quyền ghi upstream |
| Thiết bị pin/xe/GPS | Package1, EntireCar1, GPSINFO1 và dữ liệu chuẩn hóa | Raw sample có; adapter production và protocol chính thức cần chốt |
| Nguồn chuyến/ODO | trip, odometer_daily, reading | DL/schema có; phương pháp tính cần version |
| CPO/EVSE | phiên sạc, meter, tariff, hóa đơn | ĐX G2; protocol theo nhà cung cấp, chưa cam kết OCPP/OCPI |
| Kế toán/ERP | chi phí, PO, invoice, đối soát | ĐX G2; xác định mã đối tượng và kỳ khóa |
| Email/SMS/mobile | thông báo | ĐX; cấu hình đầu mối, consent theo chính sách tổ chức |
| Grafana | báo cáo trực tiếp PostgreSQL | HT; kiểm soát datasource riêng, không kế thừa auth API |

## 2. API hiện có theo mã nguồn/contract

| Route | Phương thức | Ngữ nghĩa / giới hạn |
| --- | --- | --- |
| /reports/fleet-overview | GET | Ngày/scope, KPI Fleet, envelope và meta theo controller hiện tại |
| /reports/fleet-trend | GET | Khoảng ngày/scope; phiên bản/projection theo contract |
| /reports/vehicles | GET | Xe theo snapshot, phân trang cursor, scope |
| /reports/org-overview; /reports/users | GET | Tổ chức/user theo quyền và ngày |
| /reports/telemetry-overview | GET | Legacy, reporting_rate_pct 0–100; khác daily |
| /telemetry/daily | GET | date/scope; reporting_rate 0–1; object data |
| /telemetry/vehicles | GET | page_size 1..200, data_status, sort VEHICLE_ID; cursor theo nguồn |
| /reports/error-cases | GET | Legacy list có scope; không thay action-list contract |
| /action-list | GET | scope bắt buộc; filter/sort; page 1..200; revision ledger |
| /action-list/export.csv | GET | Tối đa mặc định 10.000 dòng, 8 MiB; 30s budget; snapshot nhất quán |
| /action-list/{id} | PATCH | Bearer report + permission ghi + Idempotency-Key UUID; actor server |
| /error-cases/{id} | PATCH | API operator riêng với credential vận hành; không đưa ra browser |
| /reports/requests/hourly | GET | [from,to) tối đa 31 ngày; tối đa 1000 dòng |
| /requests/top-errors | GET | Limit 1..100, mặc định 20; denominator mọi request đúng scope |
| /api/v1/events | POST | Ingest theo DTO hiện tại; không khẳng định chấp nhận trực tiếp mọi raw Package1 |
| /internal/jobs/pipeline/replay | POST | Operator, 1..30 ngày theo contract hiện có; shared writer lock |
| /internal/jobs/{job}/backfill | POST | Operator, idempotency/audit/cascade theo job |
| /_meta/freshness; /health* | GET | Sức khỏe dữ liệu/hạ tầng; phân biệt readiness/liveness |

Telemetry Parquet là runner operator hiện có, không phải public HTTP export. Thêm API CRUD master, inspection, issue, WO, charging, expense là ĐX. Tên route đề xuất /api/v1/vehicles, /drivers, /assignments, /inspections, /vehicle-issues, /work-orders, /charging-sessions, /expenses phải được API design review trước dùng; chúng không phải các endpoint đang chạy trong repo này.

HTTP hiện có thường dùng 401 xác thực, 403 quyền, 409 conflict nghiệp vụ/idempotency, 422 validation/cursor và 503 timeout/outage; legacy có trường hợp 400. UI phải theo contract từng route. Error có trace ID, không lộ SQL/stack/token.

## 3. Chuẩn hóa bản tin telemetry

Giữ raw bất biến với message_type, received_at, payload, schema_version và nguồn. payload.timestamp là epoch giây trong sample; không đoán mili giây. Mapping cần device_id/IMEI, vehicle_id, pin và khoảng hiệu lực. GPSINFO1 có cấu trúc batch cần decode theo mẫu/protocol; không giả mọi message có cùng field.

Package1 sample: soc/soh chia 10 ra %; total_voltage chia 10 ra V; min/max_cell_temp chia 10 ra °C; min/max_cell_voltage giữ mV. Generator đặt total_current ở đơn vị 0,1 A; kiểm tra hợp đồng firmware trước production. Điện năng/capacity có scale riêng phải xác nhận, không nhân chung mọi field. Các cờ protection phải giữ mã gốc và firmware version.

Tọa độ độ thập phân; current dương=sạc, âm=xả là giả định mẫu. Không dùng mapping hiện tại để gán lại toàn bộ lịch sử pin tháo/lắp. Không nhận được IMEI/xe thì quarantine, không gán theo tên driver/biển số gần giống.

## 4. Hợp đồng sự kiện đề xuất

Envelope chuẩn mới: event_id, event_type, schema_version, source_system, source_event_id, occurred_at, received_at, aggregate_type/id, tenant reference, payload, correlation_id. event_id/source_event_id chống trùng; payload validate theo version. Event correction tham chiếu event gốc, lý do và thời gian có hiệu lực; không xóa raw. Chữ ký webhook và replay protection theo khả năng nguồn; retry có backoff, cap và DLQ. Không khẳng định ingest DTO hiện tại đã có đủ các trường này.

## 5. Yêu cầu phi chức năng

| Mã | Yêu cầu | Tiêu chí xác minh / trạng thái |
| --- | --- | --- |
| NFR-01 | Cách ly tenant từ query đến export/cache | Test SELF_ONLY/subtree/GLOBAL, tenant gần tên, NULL tenant, revoke, DENY; không rò metric/lineage |
| NFR-02 | Xác thực production | ĐX SSO/OIDC, lifecycle/revocation; token map hiện tại là cơ chế demo/backend, cần quyết định IAM |
| NFR-03 | Bí mật và truyền dữ liệu | ĐX HTTPS, secret store, rotate; không log token/password/ciphertext/PII thừa |
| NFR-04 | Tính nguyên tử và đồng thời | Dữ liệu + audit + idempotency + ledger cùng transaction; race giao xe/WO/stock có test |
| NFR-05 | Chính xác lịch sử | Snapshot/revision và mapping hiệu lực; nêu rõ thuộc tính chỉ có current source |
| NFR-06 | Hiệu năng báo cáo | HT query timeout 5s; không hiểu là SLA p95. ĐX p95<=2s ở workload sẽ chốt; ghi dataset/concurrency/cold-warm |
| NFR-07 | Tải thiết kế | CXN số xe active, message/s, điểm GPS/ngày, người đồng thời, dung lượng ảnh; chưa dùng 168 xe sample làm cam kết |
| NFR-08 | Khả dụng / phục hồi | ĐX availability 99,5%/tháng, RPO 24h, RTO 4h để thảo luận; phải ký và drill backup/restore trước production |
| NFR-09 | Độ mới | HT scheduler mặc định tắt; lịch cấu hình 02:00 +07, watchdog grace 30m và SLA 2h. CXN freshness production theo nguồn |
| NFR-10 | Cache/projection | Redis lỗi fallback; MV chỉ dùng khi vector khớp; không phục vụ revision cũ sau correction |
| NFR-11 | Quan sát vận hành | Log trace ID, run log, alert/runbook, metric request/job; collector request thực là phụ thuộc mở |
| NFR-12 | Xuất dữ liệu | Cùng snapshot quyền/dataset; cap rõ, không truncate; CSV chống formula; Parquet checksum/manifest |
| NFR-13 | Đa quốc gia | DATE nghiệp vụ và timestamp có TZ; config country/currency/unit; hiện trạng báo cáo +07 không mặc định đủ múi giờ từng quốc gia |
| NFR-14 | Lưu trữ và quyền riêng tư | CXN thời hạn telemetry thô/GPS/ảnh/audit/chứng từ theo mục đích; xóa/ẩn/anonymize theo chính sách được duyệt |
| NFR-15 | Khả năng sử dụng | ĐX desktop responsive, nhãn Việt, keyboard/contrast; biểu mẫu không mất dữ liệu khi validation |
| NFR-16 | Tương thích và nâng cấp | Version schema/API; contract tests; migration tăng phiên bản, không sửa V1–V27 đã áp dụng |

Đây là thiết kế nghiệp vụ và kỹ thuật, không đưa ra kết luận tuân thủ pháp lý hoặc tiêu chuẩn an toàn. Các mục có CXN/ĐX là tiêu chí đề xuất để stakeholder ký, không là chứng cứ hệ thống đang đạt.

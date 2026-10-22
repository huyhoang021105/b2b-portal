# Phụ lục schema J2 — nguyên văn tài liệu nguồn

Phiên bản: 1.0 · Ngày: 22/10/2026 · Trạng thái: Dự thảo đầy đủ để thẩm định nghiệp vụ

Nguồn: docs/data-dictionary-j2.md. Giữ nguyên nội dung, kể cả giới hạn phiên bản.

# Data Dictionary — Track J2 (Error Report, Action List & Telemetry)

Tài liệu hợp đồng kỹ thuật định nghĩa 100% các bảng và cột dữ liệu do J2 phụ trách quản lý.

---

## 1. `ops.request_log` — Raw HTTP Request Log
- **Mục đích:** Nhật ký lưu vết toàn bộ lưu lượng HTTP request vào hệ thống phục vụ phân tích độ trễ và tỷ lệ lỗi.
- **Grain:** Mỗi dòng đại diện cho một HTTP request cụ thể đã được phục vụ.

| Tên cột | Kiểu dữ liệu | Nullable | Ràng buộc / Mặc định | Ý nghĩa & Mô tả |
|---|---|---|---|---|
| `id` | BIGINT | NO | GENERATED ALWAYS AS IDENTITY PK | Khóa chính tự tăng |
| `occurred_at` | TIMESTAMPTZ | NO | | Thời điểm máy chủ xử lý xong request (UTC) |
| `country_code` | VARCHAR(2) | NO | | Mã quốc gia (ví dụ: `vn`, `id`) |
| `tenant_path` | ltree | NO | GIST index | Scope đường dẫn phân cấp tenant (`identity.tenant`) |
| `organization_id` | BIGINT | YES | | ID tổ chức/doanh nghiệp vận tải |
| `actor_user_id` | BIGINT | YES | | ID người dùng thực hiện thao tác |
| `request_id` | UUID | NO | | Mã định danh duy nhất của request |
| `correlation_id` | VARCHAR(100) | YES | | Mã tương quan chuỗi gọi qua các microservices |
| `http_method` | VARCHAR(10) | NO | | Phương thức HTTP (`GET`, `POST`, `PUT`, `DELETE`, ...) |
| `route_template` | VARCHAR(255) | NO | | Mẫu URI định tuyến (ví dụ: `/vehicles/{id}/lock`) |
| `http_status` | SMALLINT | NO | | Mã trạng thái HTTP trả về (200, 400, 422, 500, ...) |
| `duration_ms` | INTEGER | NO | | Thời gian xử lý request tính bằng mili-giây |
| `outcome` | VARCHAR(20) | NO | `SUCCESS`, `CLIENT_ERROR`, `SERVER_ERROR`, `TIMEOUT` | Phân loại kết quả request |
| `component` | VARCHAR(50) | NO | | Tên component phụ trách (fleet, driver, authz, ...) |
| `error_code` | VARCHAR(100) | YES | | Mã lỗi nội bộ khi request thất bại |
| `error_category` | VARCHAR(50) | YES | `VALIDATION`, `AUTHZ`, `INTEGRATION`, `DATA`, `INFRA` | Nhóm nguyên nhân lỗi |
| `upstream` | VARCHAR(100) | YES | | Tên dịch vụ bên ngoài/hạ tầng gọi tiếp (IoT gateway, ...) |
| `message_trunc` | TEXT | YES | | Thông điệp lỗi đã cắt ngắn (không chứa PII) |
| `created_at` | TIMESTAMPTZ | NO | DEFAULT now() | Thời điểm ghi bản ghi vào DB |

---

## 2. `rpt.request_hourly_rollup` — Báo cáo tổng hợp request theo giờ
- **Mục đích:** Thống kê lưu lượng, tỷ lệ lỗi và độ trễ p50/p95/p99 theo từng giờ phục vụ giám sát và cảnh báo.
- **Grain:** `(bucket_hour, component, route_template, error_category)`

| Tên cột | Kiểu dữ liệu | Nullable | Ràng buộc / Mặc định | Ý nghĩa & Quy tắc tính |
|---|---|---|---|---|
| `id` | BIGINT | NO | IDENTITY PK | Khóa kỹ thuật |
| `bucket_hour` | TIMESTAMPTZ | NO | UNIQUE KEY component 1 | Đầu khung giờ thống kê (UTC/local) |
| `component` | VARCHAR(50) | NO | UNIQUE KEY component 2 | Tên component xử lý |
| `route_template` | VARCHAR(255) | NO | UNIQUE KEY component 3 | Mẫu URI API |
| `error_category` | VARCHAR(50) | NO | UNIQUE KEY component 4 (DEFAULT 'NONE') | Nhóm lỗi |
| `total_requests` | INTEGER | NO | DEFAULT 0 | Tổng số request trong khung giờ (`COUNT(*)`) |
| `error_count` | INTEGER | NO | DEFAULT 0 | Số request lỗi (`outcome != 'SUCCESS'`) |
| `error_rate` | NUMERIC(5,2) | YES | | Tỷ lệ lỗi `%`: `error_count * 100.0 / NULLIF(total, 0)` |
| `client_error_4xx` | INTEGER | NO | DEFAULT 0 | Số lỗi 4xx (`outcome = 'CLIENT_ERROR'`) |
| `server_error_5xx` | INTEGER | NO | DEFAULT 0 | Số lỗi 5xx (`outcome = 'SERVER_ERROR'`) |
| `timeout_count` | INTEGER | NO | DEFAULT 0 | Số lần hết giờ chờ (`outcome = 'TIMEOUT'`) |
| `p50_duration_ms` | INTEGER | YES | | Trung vị độ trễ: `PERCENTILE_CONT(0.50)` trên raw data |
| `p95_duration_ms` | INTEGER | YES | | Bách phân vị 95: `PERCENTILE_CONT(0.95)` trên raw data |
| `p99_duration_ms` | INTEGER | YES | | Bách phân vị 99: `PERCENTILE_CONT(0.99)` trên raw data |
| `created_at` | TIMESTAMPTZ | NO | DEFAULT now() | Thời điểm tạo bản ghi |
| `updated_at` | TIMESTAMPTZ | NO | DEFAULT now() | Thời điểm cập nhật cuối khi re-run rollup |

---

## 3. `ops.error_case` — Action List (Quản lý vấn đề vận hành)
- **Mục đích:** Gộp 500 lỗi cùng bản chất thành 1 issue duy nhất để đội trực ca giải quyết, không bị tràn ngập dữ liệu.
- **Grain:** Mỗi dòng đại diện cho một vấn đề vận hành theo `(tenant_path, fingerprint)`; chỉ một case đang mở cho mỗi grain.

| Tên cột | Kiểu dữ liệu | Nullable | Ràng buộc / Mặc định | Ý nghĩa & Mô tả |
|---|---|---|---|---|
| `id` | VARCHAR(50) | NO | PK | Mã case (ví dụ: `0K8Z4M2Q7EC01`) |
| `fingerprint` | VARCHAR(64) | NO | UNIQUE partial index cùng tenant | 32 ký tự đầu SHA256 của `tenant_path:legacy_hash`, trong đó `legacy_hash` là 32 ký tự đầu SHA256 của `source:component:code:rtype:rid` |
| `source` | VARCHAR(50) | NO | 6 nguồn lỗi nghiệp vụ | `VEHICLE_COMMAND`, `ASSIGNMENT_BATCH_LINE`, `ORG_SYNC_RUN`, `EXPORT_JOB`, `OUTBOX_EVENT`, `AUDIT_LOG` |
| `source_ref` | VARCHAR(100) | YES | | Tham chiếu khóa của dòng lỗi nguồn ban đầu |
| `component` | VARCHAR(50) | NO | | Tên component phát sinh sự cố |
| `error_category` | VARCHAR(50) | NO | | Phân loại nghiệp vụ lỗi |
| `error_code` | VARCHAR(100) | NO | | Mã lỗi cụ thể |
| `resource_type` | VARCHAR(50) | YES | | Loại tài nguyên ảnh hưởng (`VEHICLE`, `DRIVER`, ...) |
| `resource_id` | VARCHAR(100) | YES | | Định danh tài nguyên bị lỗi |
| `title` | VARCHAR(255) | NO | | Tiêu đề tóm tắt dễ đọc |
| `detail` | TEXT | YES | | Chi tiết kỹ thuật của lỗi |
| `severity` | VARCHAR(10) | NO | `P1`, `P2`, `P3` | Mức độ nghiêm trọng (P1: khẩn cấp, P3: thấp) |
| `occurrence_count`| INTEGER | NO | DEFAULT 1 | Số lần lỗi lặp lại được gộp vào case này |
| `first_seen_at` | TIMESTAMPTZ | NO | DEFAULT now() | Thời điểm phát hiện lần đầu tiên |
| `last_seen_at` | TIMESTAMPTZ | NO | DEFAULT now() | Thời điểm phát hiện lần gần nhất |
| `status` | VARCHAR(20) | NO | `NEW`, `ACKNOWLEDGED`, `IN_PROGRESS`, `RESOLVED`, `WONT_FIX`, `REOPENED` | Trạng thái vòng đời xử lý |
| `assignee_user_id`| VARCHAR(100) | YES | | ID người được phân công xử lý |
| `assigned_at` | TIMESTAMPTZ | YES | | Thời điểm nhận phân công |
| `due_at` | TIMESTAMPTZ | YES | | Hạn hoàn thành SLA (P1: 4h, P2: 24h, P3: 72h) |
| `resolved_at` | TIMESTAMPTZ | YES | | Thời điểm đóng sự cố |
| `resolved_by` | VARCHAR(100) | YES | | Người xác nhận đóng case |
| `resolution_note` | TEXT | YES | | Ghi chú giải pháp xử lý |

> **Quy tắc vàng của `fingerprint`:** Tuyệt đối KHÔNG chứa `correlation_id` hoặc thời gian để tránh làm vỡ cụm lỗi (khiến mỗi lỗi thành 1 dòng riêng biệt).

---

## 4. `rpt.telemetry_daily_snapshot` — Trạng thái xe theo ngày có Revision
- **Mục đích:** Lưu ảnh chụp trạng thái telemetry của từng xe theo từng ngày. Hỗ trợ nhận dữ liệu muộn bằng revision mới.
- **Grain:** `(snapshot_date, vehicle_id, revision)`

| Tên cột | Kiểu dữ liệu | Nullable | Ràng buộc / Mặc định | Ý nghĩa & Mô tả |
|---|---|---|---|---|
| `id` | BIGINT | NO | IDENTITY PK | Khóa định danh kỹ thuật |
| `snapshot_date` | DATE | NO | UNIQUE component 1 | Ngày kinh doanh báo cáo |
| `vehicle_id` | VARCHAR(50) | NO | UNIQUE component 2 | ID xe |
| `revision` | INTEGER | NO | UNIQUE component 3 (DEFAULT 1) | Phiên bản snapshot (1: chạy ban đầu, 2+: dữ liệu muộn) |
| `country_code` | VARCHAR(2) | NO | DEFAULT 'vn' | Quốc gia |
| `owning_tenant_path` | ltree | YES | GIST index | Scope quyền sở hữu xe |
| `vin` | VARCHAR(50) | YES | | Số khung VIN |
| `distance_km` | NUMERIC(10,2) | YES | | Quãng đường di chuyển trong ngày (km) |
| `odo_end_km` | NUMERIC(10,2) | YES | | Chỉ số công-tơ-mét cuối ngày (km) |
| `trip_count` | INTEGER | YES | DEFAULT 0 | Tổng số chuyến đi hoàn thành trong ngày |
| `moving_minutes` | INTEGER | YES | DEFAULT 0 | Tổng số phút di chuyển trong ngày |
| `soc_pct_last` | NUMERIC(5,2) | YES | | Phần trăm pin còn lại cuối ngày |
| `soh_pct_last` | NUMERIC(5,2) | YES | | Tình trạng sức khỏe pin (%) cuối ngày |
| `charge_cycles` | INTEGER | YES | DEFAULT 0 | Tổng chu kỳ sạc lũy kế |
| `cell_temp_max_c` | NUMERIC(5,2) | YES | | Nhiệt độ cell cao nhất ghi nhận trong ngày (°C) |
| `charging_sessions` | INTEGER | YES | DEFAULT 0 | Số lần cắm sạc trong ngày |
| `last_seen_at` | TIMESTAMPTZ | YES | | Thời điểm nhận tín hiệu cuối cùng |
| `silent_hours` | NUMERIC(6,1) | YES | | Số giờ xe im lặng không gửi telemetry |
| `data_status` | VARCHAR(20) | NO | `OK`, `PARTIAL`, `MISSING`, `STALE` | Đánh giá chất lượng dữ liệu telemetry |

---

## 5. `rpt.telemetry_daily_rollup` — Tổng hợp telemetry theo cây tổ chức
- **Mục đích:** Tổng hợp chỉ số đội xe theo từng cấp phân quyền (toàn quốc, DNVT, chi nhánh).
- **Grain:** `(snapshot_date, scope_path)` — Luôn đọc snapshot có **`MAX(revision)`**.

| Tên cột | Kiểu dữ liệu | Nullable | Ràng buộc / Mặc định | Ý nghĩa & Cách tính |
|---|---|---|---|---|
| `id` | BIGINT | NO | IDENTITY PK | Khóa kỹ thuật |
| `snapshot_date` | DATE | NO | UNIQUE component 1 | Ngày báo cáo |
| `scope_path` | ltree | NO | UNIQUE component 2 | Node tổ chức trong cây phân cấp |
| `vehicles_total` | INTEGER | NO | DEFAULT 0 | Tổng số xe thuộc quản lý của node (`biz.vehicle`) |
| `vehicles_reporting` | INTEGER | NO | DEFAULT 0 | Số xe có gửi tín hiệu telemetry trong ngày |
| `vehicles_silent` | INTEGER | NO | DEFAULT 0 | Số xe im lặng không gửi tín hiệu (`total - reporting`) |
| `reporting_rate` | NUMERIC(5,2) | YES | | Tỷ lệ truyền tin: `reporting * 100.0 / NULLIF(total, 0)` |
| `total_distance_km` | NUMERIC(12,2)| YES | DEFAULT 0 | Tổng quãng đường toàn đội xe di chuyển |
| `avg_distance_km` | NUMERIC(10,2)| YES | DEFAULT 0 | Quãng đường trung bình mỗi xe hoạt động |
| `total_trips` | INTEGER | YES | DEFAULT 0 | Tổng số chuyến đi của toàn đội xe |
| `avg_trip_distance_km`| NUMERIC(10,2)| YES | DEFAULT 0 | Chiều dài chuyến đi trung bình |
| `avg_soc_pct` | NUMERIC(5,2) | YES | | Dung lượng pin trung bình toàn đội |
| `avg_soh_pct` | NUMERIC(5,2) | YES | | Độ chai pin trung bình |
| `vehicles_soh_below_80`| INTEGER | YES | DEFAULT 0 | Số xe cảnh báo pin chai nặng (`SOH < 80%`) |
| `vehicles_temp_alert`| INTEGER | YES | DEFAULT 0 | Số xe cảnh báo quá nhiệt (`cell_temp_max > 55°C`) |

---

## 6. `ops.ingest_event` — Bảng lưu trữ Raw Event Ingestion
- **Mục đích:** Vùng đệm tiếp nhận bản tin thô `b2b-ingest` (`POST /api/v1/events`), đảm bảo tính at-least-once và idempotent.
- **Grain:** `event_id` (UUID).

| Tên cột | Kiểu dữ liệu | Nullable | Ràng buộc / Mặc định | Ý nghĩa |
|---|---|---|---|---|
| `event_id` | UUID | NO | PRIMARY KEY | Khóa định danh duy nhất chống trùng lặp |
| `occurred_at` | TIMESTAMPTZ | NO | | Thời điểm sự kiện nghiệp vụ phát sinh |
| `event_type` | VARCHAR(50) | NO | | `vehicle.state.changed`, `telemetry.ping`, `ops.error` |
| `tenant_path` | ltree | YES | GIST index | Scope phân quyền của bản tin |
| `payload` | JSONB | NO | | Nội dung chi tiết của sự kiện |
| `created_at` | TIMESTAMPTZ | NO | DEFAULT now() | Thời điểm ghi nhận vào hệ thống |

## Tuần 5: Parquet Telemetry

Hai export dưới đây đọc projection API từ snapshot REPEATABLE READ có grant và source ledger. Dataset ID không có nghĩa dump mọi revision/row của bảng cùng tên. Chỉ operator giữ DB credential chạy CLI, với caller có grant hiện hành; scope/mode được ghi trong manifest. Xem `docs/w5-j2-telemetry-projection-export.md`.

| Dataset | Grain | Quy tắc |
|---|---|---|
| telemetry_daily_snapshot | snapshot_date + vehicle_id | Mỗi Fleet vehicle trong scope; latest revision chọn toàn cục, sau đó kiểm tra scope Telemetry; không có dữ liệu nhìn thấy thì MISSING/metric NULL |
| telemetry_daily_rollup | snapshot_date + scope_path + include_descendants | Một row tổng hợp đúng scope/mode; không cộng lại rollup các ancestor |

| Cột snapshot | Parquet type | Unit / NULL |
|---|---|---|
| snapshot_date | DATE | Ngày đo theo +07 |
| vehicle_id | BIGINT | ID 64-bit; sort tăng dần |
| owning_tenant_path | VARCHAR | Scope Fleet |
| telemetry_revision | INTEGER | Revision metric latest; NULL khi không nhìn thấy snapshot |
| data_status | VARCHAR | COMPLETE/PARTIAL/MISSING/NO_DATA; giữ nguyên semantics API |
| odo_end_km | DOUBLE | km; NULL là chưa đo, không phải 0 |
| soh_pct_last | DOUBLE | % SoH; NULL là chưa đo |
| cell_temp_max_c | DOUBLE | °C; NULL là chưa đo |
| silent_hours | DOUBLE | Giờ theo snapshot nguồn; NULL khi không có metric |
| job_run_id | VARCHAR | UUID Telemetry build; NULL nếu không nhìn thấy nguồn |

Rollup có `snapshot_date: DATE`, `scope_path: VARCHAR`; `vehicles_total/reporting/silent/missing`, `vehicles_soh_below_80`, `vehicles_temp_alert` đều BIGINT (xe); `reporting_rate` DECIMAL(9,4) là tỷ lệ 0..1, NULL khi fleet rỗng; `avg_soh_pct` DOUBLE (%) và NULL nếu không có mẫu. Reporting đếm row snapshot nhìn thấy kể cả trạng thái MISSING, silent đếm Fleet vehicle không có snapshot nhìn thấy; hai khái niệm khác nhau.

Manifest: `date`, `dataset`, `scope`, `include_descendants`, `rows`, `revision`, `data_as_of`, `source_revisions`, `job_run_ids`, `columns`, `file`, `sha256`. Revision export = tổng Fleet vehicle + Telemetry snapshot counter, watermark = max committed_at nguồn đã commit; không dùng generated_at hoặc giờ xuất thay watermark. Lineage gồm build ID nguồn Fleet/Telemetry nhìn thấy trong scope, không chứa revision/job ID của Telemetry bị che. DOUBLE giữ representation của API, không cam kết số thập phân chính xác tùy ý. File không chứa credential hoặc payload request/người dùng.

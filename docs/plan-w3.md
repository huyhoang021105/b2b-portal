# Kế hoạch tác chiến Tuần 3 (28/09 – 02/10/2026) — B2B Portal (Track J1 & Track J2)

> **Chủ đề chính:** **Logic lõi đúng 100% & Tích hợp FE Visualization (Grafana)**  
> **Mục tiêu tối thượng:** 
> 1. Số liệu các bảng báo cáo `rpt.*` khớp tuyệt đối 100% so với Ground Truth / Golden Dataset 30 ngày.
> 2. Test đối chiếu J1–J2 xanh (không lệch dù chỉ 1 xe giữa 2 bên, tránh bị chặn trần mức 3).
> 3. Tích hợp hoàn chỉnh công cụ trực quan hóa **Grafana** (FE/Dashboard) kết nối trực tiếp PostgreSQL, tự động nạp Dashboards cho cả 2 track.
> 4. Bảng lớn được Partition, có ít nhất 2 index mới kèm bằng chứng `EXPLAIN (ANALYZE, BUFFERS)`.
> 5. Sẵn sàng cho buổi Demo 10 phút trực quan và bài thi thực hành offline Thứ 6.

---

## 1. Kiến trúc phân tầng Frontend Visualization (Grafana)

Theo chỉ đạo của Mentor, team lựa chọn công cụ **Grafana** làm tầng hiển thị (FE / Visualization Layer) tích hợp vào hệ thống:

```mermaid
flowchart TD
    subgraph DataSources ["Data Sources & Ingestion"]
        E["Clients (Bản tin)"] -->|"POST /api/v1/events"| APP["Spring Boot App (b2b-ingest)"]
        APP -->|"Write-Ahead Buffer"| RAW["ops.ingest_event"]
        SRC["Bảng nguồn biz / ops / telemetry"]
    end

    subgraph BatchJobs ["Tuần 3 Core Logic Jobs"]
        RAW --> J2_JOB["J2: Percentile & Error Detector"]
        SRC --> J1_JOB["J1: Daily Vehicle Snapshot & Rollup"]
        SRC --> J2_TEL["J2: Telemetry Snapshot & Revision Rollup"]
    end

    subgraph Storage ["PostgreSQL 15 Reporting Tables (rpt.*)"]
        J1_JOB --> T1["rpt.fleet_daily_rollup<br/>rpt.vehicle_daily_snapshot"]
        J2_JOB --> T2["rpt.request_hourly_rollup<br/>ops.error_case"]
        J2_TEL --> T3["rpt.telemetry_daily_rollup<br/>rpt.telemetry_daily_snapshot"]
    end

    subgraph Visualization ["FE Visualization Layer (Grafana)"]
        GRAFANA["Grafana OSS (Port 3000)<br/>Auto-provisioned Datasource"]
        T1 -->|"SQL Query"| GRAFANA
        T2 -->|"SQL Query"| GRAFANA
        T3 -->|"SQL Query"| GRAFANA
        
        GRAFANA --> D1["Dashboard 1: Fleet & Org Overview (J1)"]
        GRAFANA --> D2["Dashboard 2: Operations Error & Action List (J2)"]
        GRAFANA --> D3["Dashboard 3: Telemetry & Battery Health (J2)"]
    end
```

### Ưu điểm khi tích hợp Grafana:
* **Không làm phân tán nguồn lực:** Tận dụng trực tiếp dữ liệu chuẩn từ PostgreSQL `rpt.*`, không tốn hàng tuần viết code giao diện HTML/React từ đầu.
* **Thời gian thực & Tự động hóa:** Tích hợp trực tiếp vào `docker-compose.yml`, tự động nạp cấu hình Datasource và Dashboards qua file cấu hình JSON/YAML (`provisioning`). Khi gõ `docker compose up`, toàn bộ giao diện đã sẵn sàng mà không cần bấm cấu hình bằng tay.
* **Chuẩn công nghiệp:** Đáp ứng chính xác yêu cầu giám sát vận hành B2B, cung cấp đầy đủ biểu đồ Time-series, Phân bố Donut, Bảng Action List, Heatmap và Cảnh báo.

---

## 2. Bảng phân công trách nhiệm chi tiết (RACI Matrix)

| Hạng mục nghiệp vụ | Track J1 (Fleet & Org Snapshot) | Track J2 (Error Report & Telemetry) | Điểm chạm & Hợp đồng dùng chung |
|---|---|---|---|
| **1. Snapshot hằng ngày** | - `BuildVehicleDailySnapshot(D)`: đọc nguồn tại D, tính `unassigned_days`, `is_new`, `status_changed` so với D-1.<br>- `BuildOrgDailySnapshot`, `BuildUserDailySnapshot`. | - `BuildTelemetryDailySnapshot(D)`: phân loại 7 `data_status`, tính `silent_hours`, lưu snapshot `revision = 1`. | - Phân định ranh giới ngày snapshot (Asia/Ho_Chi_Minh, UTC+07:00 theo Decision 006 §2).<br>- Không đọc lại bảng nguồn khi so sánh D-1. |
| **2. Rollup phân cấp theo cây & Thời gian** | - `BuildFleetDailyRollup`: Rollup theo cây ltree `scope_path` cho mọi tổ tiên (`<@`), tính `added_1d`/`removed_1d`. | - `BuildRequestHourlyRollup`: tính p50/p95/p99 từ dữ liệu thô bằng `PERCENTILE_CONT`.<br>- `BuildTelemetryDailyRollup`: đọc `latestRevision`. | - Mẫu số = 0 trả `NULL`, không trả 0.<br>- Scope/giờ rỗng vẫn sinh dòng.<br>- **J2 đọc `vehicles_total` trực tiếp từ snapshot J1 (`rpt.vehicle_daily_snapshot`)** làm mẫu số `reporting_rate`. |
| **3. Xử lý sự cố (Action List)** | *(Không phụ trách)* | - `DetectErrorCases`: gộp lỗi theo `fingerprint = SHA256(source, component, error_code, resource_type, resource_id)`.<br>- Quản lý trạng thái: `NEW`, `IN_PROGRESS`, `RESOLVED`, `REOPENED`. | - `correlation_id` và timestamp tuyệt đối không đưa vào fingerprint. |
| **4. Triển khai FE Grafana (Mới)** | - Thiết kế **Dashboard 1: Fleet & Org Overview**: biến động đội xe, phân bố trạng thái xe, tỷ lệ gán tài xế theo tenant. | - Cấu hình service `grafana` trong `docker-compose.yml`, auto-provisioning Datasource.<br>- Thiết kế **Dashboard 2: Operations Error & Action List** và **Dashboard 3: Telemetry & Battery Health**. | - Dùng chung tài khoản read-only kết nối DB.<br>- Dashboards lưu dưới dạng JSON trong thư mục `grafana/dashboards/`. |
| **5. Tối ưu CSDL & Partition** | - Bảng chiều `dim_tenant`, `dim_date`. Batch insert và Partition bảng snapshot xe. | - Partition `ops.request_log` & `rpt.request_hourly_rollup`. Đánh Partial Index và BRIN Index. | - Chuẩn bị 2 query có `EXPLAIN (ANALYZE, BUFFERS)` trước và sau khi đánh index. |
| **6. Kiểm thử & Đối chiếu** | - Golden test 4 bảng `rpt.*` đội xe khớp 30 ngày. | - Golden test `request_hourly`, `error_case`, `telemetry_*` khớp 30 ngày. | - **Test đối chiếu J1–J2:** assert `fleet_daily_rollup.total_vehicles == telemetry_daily_rollup.vehicles_total` trên mọi scope. |

---

## 3. Lịch trình tác chiến chi tiết từng ngày (28/09 – 02/10/2026)

```mermaid
gantt
    title TIẾN ĐỘ THỰC HIỆN TUẦN 3 (28/09 - 02/10/2026)
    dateFormat  YYYY-MM-DD
    section Thứ 2 (28/09)
    Thống nhất contract & Clean code       :done, 2026-09-28, 1d
    Fix Docker Compose & Thông luồng Ingest:done, 2026-09-28, 1d
    section Thứ 3 (29/09 - Hôm nay)
    J1: BuildVehicleDailySnapshot + D-1 diff :active, 2026-09-29, 1d
    J2: Percentile Engine & Error Fingerprint:active, 2026-09-29, 1d
    Dựng khung Grafana trong docker-compose :active, 2026-09-29, 1d
    section Thứ 4 (30/09)
    J1: FleetDailyRollup (ltree) & Dim tables:2026-09-30, 1d
    J2: TelemetrySnapshot & Revision Rollup :2026-09-30, 1d
    Provisioning Datasource & Query Grafana :2026-09-30, 1d
    Đọc code chéo J1 - J2 (15h - 16h)       :crit, 2026-09-30, 1d
    section Thứ 5 (01/10)
    Tối ưu Partition & Index (EXPLAIN)      :2026-10-01, 1d
    Hoàn thiện 3 Dashboards Grafana         :2026-10-01, 1d
    Viết Test đối chiếu chéo J1-J2 & Golden :crit, 2026-10-01, 1d
    Ôn thi thực hành offline Thứ 6          :2026-10-01, 1d
    section Thứ 6 (02/10)
    Demo 10 phút trực quan bằng Grafana     :crit, 2026-10-02, 1d
    Bài thi thực hành offline 90 phút       :crit, 2026-10-02, 1d
    Chấm điểm & Chốt việc tuần 4            :2026-10-02, 1d
```

---

### 📌 Thứ 2 (28/09) — [ĐÃ HOÀN THÀNH]
* **Kết quả:**
  1. Thống nhất hợp đồng dữ liệu giữa J1 & J2: quy ước `unassigned_days`, ranh giới ngày snapshot, xử lý xe tái tạo / xoá giữa kỳ.
  2. Xử lý triệt để các cảnh báo kiến trúc/bảo mật: không lộ payload/secret khi gặp lỗi JSON, validate regex ltree `tenant_path`, merge MR !26.
  3. Xử lý xung đột trùng lặp bean `TraceIdFilter` (MR !27), đảm bảo toàn bộ test vượt qua.
  4. Hoàn thành tài liệu tổng thể luồng dữ liệu E2E (`docs/luong-du-lieu-va-kien-truc.md`).
  5. Sửa lỗi `docker compose up -d --scale client=3`, đẩy live thành công 2.800+ sự kiện vào buffer `ops.ingest_event`.

---

### 📌 Thứ 3 (29/09 - HÔM NAY): Core Logic Cấp Bản Ghi & Dựng Khung FE Grafana
* **Track J1:**
  - Viết usecase `BuildVehicleDailySnapshot(snapshot_date)`:
    - Quét bảng nguồn xe tại ngày D, trích xuất driver đang active tại thời điểm D.
    - So sánh với snapshot ngày D-1 (đọc từ bảng snapshot D-1, không đọc lại nguồn) để xác định `is_new`, `status_changed`.
    - Tính logic `unassigned_days`: xe mới chưa gán driver bắt đầu từ 0; mỗi ngày không có driver cộng thêm 1; gán driver thì reset về 0.
* **Track J2 (Bạn):**
  - Viết `BuildRequestHourlyRollup(bucket_hour)`:
    - Tính toán percentile p50, p95, p99 trên dữ liệu thô `ops.request_log` sử dụng hàm `PERCENTILE_CONT(p) WITHIN GROUP (ORDER BY latency_ms)`.
    - Tính `error_rate = error_count / NULLIF(total_count, 0)`.
    - Xử lý các khung giờ trống: sinh bản ghi với count = 0, rate = null.
  - Viết domain service `ErrorCaseDetector`:
    - Triển khai thuật toán băm `fingerprint = SHA256(source + ":" + component + ":" + error_code + ":" + resource_type + ":" + resource_id)`.
    - Quản lý chuyển trạng thái: tạo mới `NEW`, tăng `occurrence_count` khi trùng case đang mở, chuyển sang `REOPENED` nếu case đã từng `RESOLVED`.
* **Phần FE Visualization (Grafana):**
  - Khai báo service `grafana` trong `docker-compose.yml` (port 3000:3000), cấu hình đường dẫn provisioning `grafana/provisioning/`.
* **Tiêu chí xong trong ngày (DoD):**
  - Unit test cho các class logic lõi chạy xanh 100%. Container `grafana` khởi động thành công qua Docker Compose.

---

### 📌 Thứ 4 (30/09): Rollup Phân Cấp & Cấu Hình Datasource / Queries Cho Grafana
* **Track J1:**
  - Viết usecase `BuildFleetDailyRollup`:
    - Rollup tập hợp xe theo cây ltree `scope_path` cho mọi tổ tiên bằng toán tử `<@`.
    - Tính toán `added_1d`/`removed_1d` và `added_7d`/`removed_7d`.
  - Viết migration tạo bảng chiều `dim_tenant` và `dim_date` phục vụ Star Schema.
  - Soạn các câu truy vấn SQL hiển thị cho **Dashboard 1: Fleet Overview**.
* **Track J2 (Bạn):**
  - Viết usecase `BuildTelemetryDailySnapshot`:
    - Chụp trạng thái telemetry trong ngày, tính `silent_hours`.
    - Phân loại 7 `data_status`. Khởi tạo `revision = 1`.
  - Viết usecase `BuildTelemetryDailyRollup`:
    - Đọc dữ liệu snapshot có `revision` cao nhất trong ngày.
    - Lấy `vehicles_total` trực tiếp từ bảng snapshot của J1 (theo hợp đồng đã chốt).
    - Tính tỷ lệ báo cáo `reporting_rate`, cảnh báo nhiệt độ pin (> 55°C) và SoH (< 80%).
* **Phần FE Visualization (Grafana):**
  - Cấu hình file `grafana/provisioning/datasources/postgres.yaml` để Grafana tự động kết nối vào PostgreSQL `b2b_portal` khi vừa start.
  - Viết các câu SQL native cho Panels: Latency p95/p99 theo giờ, Error rate, Spike lúc 02:00 sáng.
* **Việc chung (15:00 - 16:00):**
  - **Đọc code chéo (Cross-review):** J1 và J2 kiểm tra PR của nhau, verify việc tuân thủ Clean Architecture và kiểm tra dữ liệu hiển thị trên Grafana.

---

### 📌 Thứ 5 (01/10): Tối Ưu Hiệu Năng, Hoàn Thiện 3 Dashboards & Test Đối Chiếu
* **Cả 2 track:**
  - **Partitioning:** Áp dụng Range Partition theo tháng/ngày cho các bảng dữ liệu lớn (`ops.request_log`, `rpt.vehicle_daily_snapshot`).
  - **Indexing:** Thêm Partial Index trên `error_case`, BRIN Index trên các cột `occurred_at`, `bucket_hour`. Chạy `EXPLAIN (ANALYZE, BUFFERS)` ghi nhận kết quả.
  - **Viết Test đối chiếu chéo (Cross-Reconciliation Test):**
    - Viết Integration Test kiểm tra tính nhất quán số liệu: `fleet_daily_rollup.total_vehicles == telemetry_daily_rollup.vehicles_total` trên mọi node cây tenant.
  - **Kiểm chứng Golden Dataset 30 ngày:** Chạy toàn bộ pipeline trên bộ dữ liệu giả lập 30 ngày, đảm bảo kết quả trùng khớp 100% với file `ground_truth.json`.
* **Phần FE Visualization (Grafana):**
  - Hoàn thiện và export 3 Dashboards JSON vào `grafana/provisioning/dashboards/`:
    1. `fleet_overview.json`: Biểu đồ tổng xe, xe theo trạng thái, xe chưa gán tài xế.
    2. `ops_error_action_list.json`: Top lỗi theo fingerprint, biểu đồ spike 02:00, bảng Action List có trạng thái.
    3. `telemetry_battery_health.json`: Reporting rate, biểu đồ cảnh báo SoH < 80% và nhiệt độ > 55°C.
  - Kiểm tra đối chiếu số liệu trên Grafana khớp 100% với Golden Dataset.
* **Ôn tập chuẩn bị thi offline:** Luyện tập `git bisect`, `git blame`, viết native SQL Window Functions và điền trạng thái vòng đời error case trên giấy.

---

### 📌 Thứ 6 (02/10): Demo Trực Quan Bằng Grafana & Bài Thi Offline
* **Sáng (09:00 – 12:00):**
  - **09:00 – 09:10 (Demo 10 phút trước Mentor):** 
    - Khởi động hệ thống từ máy trống qua `docker compose up -d`.
    - Trực tiếp mở **Grafana Dashboard** trên trình duyệt (`http://localhost:3000`) để trình diễn số liệu trực quan thay vì chỉ xem bảng SQL thô.
    - Show kết quả test đối chiếu J1–J2 xanh và khớp 100% Golden Dataset 30 ngày.
  - **09:15 – 10:45 (90 phút):** Làm bài kiểm tra thực hành offline:
    - Xử lý Git (`git bisect`, `git blame`, PR 5 mục chuẩn).
    - Viết câu lệnh Window Function / Percentile trên SQL.
    - Viết lớp logic `ErrorCaseDetector.java` hoặc `TelemetryRevision.java`.
    - Truy vết và điền thủ công trạng thái vòng đời của error case trên giấy.
* **Chiều (14:00 – 14:45):**
  - Nhận điểm đánh giá Tuần 3, nhận đáp án bài thi, đối chiếu lỗi sai và chốt phạm vi công việc Tuần 4 (Pipeline Idempotency, ShedLock & Backfill).

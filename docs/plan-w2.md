# Kế hoạch tác chiến Tuần 2 (21/09 – 25/09/2026) — B2B Portal (J1 & J2)

> **Mục tiêu tối thượng của Tuần 2:** Service chạy Flyway từ DB trống, dòng dữ liệu thật chảy vào DB qua track bản tin (scale client=3, lost=0, duplicated=0), query rollup đầu tiên khớp 100% đáp án, và sẵn sàng cho bài thi offline Thứ 6.

---

## 1. Bảng phân công trách nhiệm (RACI)

| Hạng mục | J1 (Fleet & Org/User) | J2 (Error Report & Telemetry) | Dùng chung / Điểm chạm |
|---|---|---|---|
| **Hạ tầng DB & Flyway** | Viết `V3` (`rpt.vehicle_daily_snapshot`, `fleet_daily_rollup`, `org_daily_snapshot`, `user_daily_snapshot`, `dim_tenant`, `dim_date`) | Viết `V4` (`ops.request_log`, `rpt.request_hourly_rollup`), `V6` (`ops.error_case`, `rpt.telemetry_daily_snapshot`, `rpt.telemetry_daily_rollup`) | `V1__source_schemas.sql` và `V2__job_run_log.sql` |
| **Track Bản Tin (`chung/06`)** | Client generator `vehicle.state.changed` (200 xe, 30 ngày) $\rightarrow$ `ground_truth_fleet.json` | Client generator `telemetry.ping` + `ops.error` (50k req/ngày, spike 02:00, revision 2) $\rightarrow$ `ground_truth_telemetry.json` | Service nhận `b2b-ingest` (`POST /api/v1/events`), JSON envelope chuẩn, idempotent upsert |
| **Query Rollup đầu tiên** | Query `fleet_daily_rollup` 1 ngày khớp đáp án | Query `request_hourly_rollup` 1 giờ có `PERCENTILE_CONT(p50, p95, p99)` khớp đáp án | Native projection, triệt tiêu N+1, 2 index có `EXPLAIN (ANALYZE, BUFFERS)` |
| **Controller API** | `GET /reports/fleet-overview` có `@Valid` DTO | Action List / Error API có `@Valid` DTO | Trả HTTP 422 đúng envelope, `@RestControllerAdvice` không lộ stack trace, log có `traceId` |
| **Benchmark B1** | Đo hiệu năng bản tin xe | Đo hiệu năng bản tin telemetry/lỗi | Chạy `--scale client=3`, đo 60s $\rightarrow$ `bench/result-w2.json` (bắt buộc lost=0, dup=0) |
| **Tài liệu** | Data Dictionary các bảng `rpt.*` của J1 | Data Dictionary các bảng `ops.*`, `rpt.*` của J2 | Cập nhật `bench/README.md` thông số máy |

---

## 2. Lịch trình tác chiến chi tiết (Từ Thứ 3 22/09 đến Thứ 6 25/09)

```mermaid
gantt
    title TIẾN ĐỘ THỰC TẾ TUẦN 2 (22/09 - 25/09/2026)
    dateFormat  YYYY-MM-DD
    section Thứ 3 (22/09 - Hôm nay)
    Merge V1 & V2 vào develop          :done, 2026-09-22, 1d
    Viết Flyway V3 (J1) & V4/V6 (J2)   :active, 2026-09-22, 1d
    section Thứ 4 (23/09 - Ngày mai)
    Dựng service nhận b2b-ingest       :2026-09-23, 1d
    Client generator sinh dữ liệu giả  :2026-09-23, 1d
    Đọc code chéo J1 - J2 (15h - 16h)  :crit, 2026-09-23, 1d
    section Thứ 5 (24/09)
    Query Rollup 1 giờ / 1 ngày        :2026-09-24, 1d
    Chạy Benchmark B1 (scale client=3) :2026-09-24, 1d
    Controller DTO & Data Dictionary   :2026-09-24, 1d
    Ôn thi thực hành offline           :2026-09-24, 1d
    section Thứ 6 (25/09)
    Demo sáng 10 phút                  :2026-09-25, 1d
    Bài thi offline 90 phút            :crit, 2026-09-25, 1d
    Vấn đáp 10 phút nhân hệ số         :crit, 2026-09-25, 1d
```

---

### 📌 THỨ 3 (22/09 - HÔM NAY): Hoàn thành Flyway Migrations từ DB trống

1. **Việc chung:** 
   - Merge PR `feature/j2/w2-flyway-v1-v2` (`V1__source_schemas.sql`, `V2__job_run_log.sql`, `004-shared-contracts.md`) vào `develop`.
   - Cả hai kéo `develop` về máy cục bộ.
2. **J1:** 
   - Tạo nhánh `feature/j1/w2-flyway-fleet-schema`.
   - Viết `V3__rpt_fleet_snapshots.sql`: Tạo các bảng snapshot xe và tổ chức, khóa unique key `(snapshot_date, vehicle_id)` và `(snapshot_date, scope_path)`.
3. **J2 (Bạn):**
   - Tạo nhánh `feature/j2/w2-flyway-error-telemetry`.
   - Viết `V4__ops_request_log_and_hourly_rollup.sql` và `V6__ops_error_case_and_telemetry.sql`.
   - Khóa unique key `(bucket_hour, component, route_template, error_category)` và unique partial index `error_case(fingerprint) WHERE status NOT IN ('RESOLVED','WONT_FIX')`.
4. **Tiêu chí xong trong ngày:** 
   - Chạy thử migration trên database trống: toàn bộ bảng được tạo sạch sẽ, không lỗi cú pháp.

---

### 📌 THỨ 4 (23/09 - NGÀY MAI): Track Bản Tin & Buổi Đọc Code Chéo

1. **Xây dựng `b2b-ingest` (Service nhận bản tin):**
   - Endpoint: `POST /api/v1/events`.
   - Validate DTO $\rightarrow$ Ghi Postgres bằng `ON CONFLICT (event_id) DO NOTHING` $\rightarrow$ Trả HTTP 200 sau khi DB đã commit (không ACK trước).
2. **Client Generator (Sinh dữ liệu giả có đáp án):**
   - **J1:** Sinh 30 ngày dữ liệu `vehicle.state.changed` (200 xe, có xe mới, xe xóa giữa kỳ, xe đổi tenant, xe chưa gán tài xế > 7 ngày). Xuất `ground_truth_fleet.json`.
   - **J2:** Sinh `telemetry.ping` (đủ 7 `data_status`, có telemetry đến muộn ngày D+1 sinh revision 2) và `ops.error` (lỗi từ 6 nguồn, 50k request/ngày, **có spike lúc 02:00 sáng do batch**). Xuất `ground_truth_telemetry.json`.
3. **🎯 ĐIỂM HẸN BẮT BUỘC (15:00 – 16:00): ĐỌC CODE CHÉO (PEER REVIEW)**
   - J1 và J2 ngồi lại 60 phút đọc code và review PR của nhau (theo đúng lịch cố định tại `chung/01`).
   - Kiểm tra ranh giới Clean Architecture (`domain` không import `adapter`/framework).
   - Kiểm tra tính đồng bộ của `scope_path` và bảng `ops.job_run_log`.

---

### 📌 THỨ 5 (24/09): Query Rollup, Đo Benchmark B1 & Chuẩn Bị Bài Thi

1. **Query Rollup đầu tiên:**
   - **J1:** Native query tính `fleet_daily_rollup` cho 1 ngày $\rightarrow$ Khớp 100% kết quả với file đáp án.
   - **J2:** Native query tính `request_hourly_rollup` cho 1 giờ có hàm **`PERCENTILE_CONT(0.5 / 0.95 / 0.99)`** $\rightarrow$ Khớp 100% file đáp án.
   - Bật `show-sql`, kiểm tra số lượng query, triệt tiêu lỗi N+1.
   - Mỗi bạn đánh 2 index và xuất kết quả `EXPLAIN (ANALYZE, BUFFERS)` trước/sau.
2. **Chạy Benchmark B1 (`chung/06`):**
   - Cấu hình `docker compose up -d --scale client=3`.
   - Chạy đẩy bản tin liên tục trong 60 giây.
   - Đo thông lượng và lưu vào `bench/result-w2.json` (`msg/s`, `p95_ms`, **yêu cầu bắt buộc: `lost = 0`, `duplicated = 0`**).
   - Cập nhật thông tin cấu hình máy vào `bench/README.md`.
3. **API DTO & Hoàn thiện Data Dictionary:**
   - Cấu hình `@Valid` DTO cho controller, trả về HTTP 422 đúng envelope khi validate thất bại.
   - `@RestControllerAdvice` log JSON có `traceId`, không để lộ stack trace.
   - Hoàn thành định nghĩa 100% các cột trong Data Dictionary của từng người.
4. **Luyện tập các dạng bài thi offline Thứ 6:**
   - Git: Xử lý conflict khi `git rebase`, sử dụng `git stash` và `git stash pop`.
   - Docker: Tập sửa file `docker-compose.yml` bị lỗi cổng/volume/mạng.
   - SQL: Viết lệnh upsert `INSERT ... ON CONFLICT (key) DO UPDATE` chạy 2 lần liên tiếp số liệu không đổi.

---

### 📌 THỨ 6 (25/09): Nghiệm Thu Tuần 2 & Bài Kiểm Tra Offline

* **09:00 – 09:30 (Demo 10 phút trước mentor):**
  - Chạy `docker compose down -v && docker compose up -d` từ máy trống.
  - Chờ service tới trạng thái ready.
  - Chạy script kiểm tra query rollup $\rightarrow$ Khớp số liệu file đáp án.
  - Mở file `bench/result-w2.json` chứng minh lost = 0, duplicated = 0.
* **09:30 – 11:00 (Bài thi offline 90 phút - Không mạng, không AI):**
  - Phần A: Git và công cụ (15p - 2đ).
  - Phần B: SQL và cơ sở dữ liệu (25p - 3đ).
  - Phần C: Code Java Spring Boot theo stack (35p - 3đ).
  - Phần D: Bài toán trong tuần làm trên giấy (15p - 2đ).
* **11:00 – 11:30 (Vấn đáp 10 phút trực tiếp với mentor - Nhân hệ số điểm):**
  - Mentor mở ngẫu nhiên code đã viết và hỏi: *"Bỏ dòng này đi thì sao?", "Nếu đầu vào là X thì ra gì?", "Vì sao chọn composite index theo thứ tự cột này?"*
* **Chiều Thứ 6:** Nhận điểm, đáp án, 30 phút tự chữa bài và chốt kế hoạch Tuần 3.

---

## 3. Checklist tự kiểm tra trước 18:00 Thứ 5

- [ ] `docker compose down -v && docker compose up -d` chạy từ DB trống thành công.
- [ ] Flyway tự nạp từ `V1` đến `V6` không lỗi.
- [ ] Ingest service nhận bản tin từ 3 container client đẩy đồng thời.
- [ ] `bench/result-w2.json` có `lost = 0` và `duplicated = 0`.
- [ ] Generator sinh dữ liệu có seed cố định, chạy lại ra đúng cùng 1 bộ số.
- [ ] Query rollup 1 giờ (J2) và 1 ngày (J1) khớp 100% file đáp án.
- [ ] Bộ test `ArchUnit` xanh (không vi phạm ranh giới Clean Architecture).
- [ ] Đã có 2 index kèm kết quả so sánh `EXPLAIN (ANALYZE, BUFFERS)` trước và sau.
- [ ] Hoàn thành Data Dictionary đầy đủ mọi cột mới tạo.
- [ ] Controller trả HTTP 422 đúng envelope khi DTO sai định dạng, log có `traceId`.


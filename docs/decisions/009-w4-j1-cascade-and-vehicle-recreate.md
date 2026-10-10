# 009 — Cascade khi sửa dữ liệu xe lịch sử, xe xoá/tạo lại và fixture demo (J1 tuần 4)

- **Trạng thái:** Đã chốt (J1), chờ J2 review C4 và mục "Fixture demo"
- **Ngày:** 2026-10-06
- **Căn cứ:** `docs/plan-w4.md` mục 2.5 và T10; decision 006 mục 4 (định nghĩa `is_new`, `added_*`/`removed_*`); decision 007 mục 3–4 (`deleted_at`); decision 008 (chạy lại một ngày không tự tính lại các ngày sau)

## Bối cảnh

Tuần 3 mỗi job J1 xoá rồi ghi lại cả ngày D trong một transaction. Các cột so với ngày trước (`is_new`, `status_changed`, `unassigned_days`, `added_*`/`removed_*`) của ngày **sau** D đã được tính từ dữ liệu cũ của D. Khi bản tin xe ngày D đến muộn hoặc được sửa, chỉ chạy lại D thì D+1… sai mà không có lỗi nào báo. Decision này chốt phạm vi phải tính lại (đầu vào cho backfill, nhóm E) và quy tắc cho xe xoá/tạo lại cùng `vehicle_id`.

## Bảng phụ thuộc vào `rpt.vehicle_daily_snapshot`

| Bảng | Đọc snapshot xe của ngày | Nguồn |
|---|---|---|
| `rpt.vehicle_daily_snapshot` ngày k | k−1 (diff `SnapshotDiff`) | `BuildVehicleDailySnapshotService` |
| `rpt.fleet_daily_rollup` ngày k | k, k−1 (`*_1d`), k−7 (`*_7d`) | `PostgresFleetDailyRollupWriterAdapter` |
| `rpt.org_daily_snapshot` ngày k | k (`vehicle_count`) | `PostgresOrgDailySnapshotWriterAdapter` |
| `rpt.telemetry_daily_rollup` ngày k (J2) | k (`vehicles_total`) | `PostgresTelemetryRollupRepositoryAdapter` |
| `rpt.user_daily_snapshot` | Không đọc | Không phụ thuộc job khác (decision 008, Phase 5b) |
| `rpt.telemetry_daily_snapshot` (J2) | Không đọc | Chỉ đọc `ops.ingest_event` |

## Quyết định — cascade

| # | Quyết định | Lý do |
|---|---|---|
| C1 | Sửa bản tin xe có `occurred_at` thuộc ngày D: rebuild **snapshot xe D..L**, trong đó L là ngày `fleet_vehicle_snapshot` SUCCESS lớn nhất. Sau đó với mỗi ngày k trong D..L, theo ngày tăng dần: fleet rollup → telemetry rollup → org snapshot. Một transaction cho mỗi job/ngày, `job_run_log` riêng từng bước | `unassigned_days` là chuỗi nối từng ngày, `is_new`/`status_changed` của k+1 đọc k, nên ảnh hưởng lan tới hết dải đã build. Không giới hạn ở D hay D+7 |
| C2 | **Chưa** dừng sớm ở Tuần 4. Ghi nhận là tối ưu hợp lệ về sau: nếu snapshot ngày k sau rebuild giống hệt bản cũ (cột nghiệp vụ) thì k+1..L cũng không đổi, vì `SnapshotDiff` chỉ đọc k−1 | Đơn giản, dễ kiểm chứng trước. Rollup `*_7d` vẫn cần k..k+7, nên tối ưu phải tính cả cửa sổ đó |
| C3 | Range mở rộng `[D, L]` được trả trong response/audit của backfill. Vượt giới hạn mỗi request (30 ngày, plan mục 2.5) thì trả `422` kèm các đoạn cần chạy theo thứ tự; không âm thầm bỏ ngày | Người vận hành phải thấy phạm vi thật. Mỗi đoạn sau có D−1 đã build nên chạy được |
| C4 | `telemetry_daily_rollup` nằm trong cascade của J1 vì `vehicles_total` đọc snapshot xe. Correction telemetry thuần (không đổi snapshot xe) **không** kéo theo cascade J1 | Giữ đối chiếu `total_vehicles = vehicles_total` (decision 006 §5.1) sau mọi lần sửa |
| C5 | Thiếu D−1 thì vẫn **FAILED** (`DailyJobPreconditions`), không tự tạo số 0. Backfill không bắt đầu được ở D nếu D−1 chưa build | Giữ quy tắc decision 008 |

**Khoảng trống hiện tại (để nhóm E làm):** chưa có gì tính L, chưa có gì phát hiện ngày sau D đã cũ. Chạy runner với `JOBS_RUN_FROM=D`, `JOBS_RUN_TO=L` là cách làm tay đúng duy nhất hiện nay.

**Cập nhật (tuần 5):** J2 đã làm backfill `POST /internal/jobs/{job}/backfill` (`PostgresBackfillService`). `expandedTo` tính L = ngày `fleet_vehicle_snapshot` SUCCESS lớn nhất (C1), từ chối khi dải mở rộng vượt 30 ngày (C3) và khi thiếu D−1 (C5). J1 không giữ một bản tính cascade riêng để tránh hai logic lệch nhau; mọi thay đổi quy tắc C1–C5 sửa ở đó. Còn mở: chưa có gì tự phát hiện ngày sau D đã cũ, người vận hành vẫn phải chỉ ra D.

## Quyết định — xe xoá và tạo lại cùng `vehicle_id`

`S(D)` là tập xe trong snapshot ngày D: bản tin hợp lệ cuối cùng trước `(D+1) 00:00 +07` có `deleted_at` NULL hoặc `deleted_at >= D 00:00 +07` (`PostgresVehicleStateSourceAdapter`).

| # | Tình huống | Kết quả |
|---|---|---|
| R1 | Xoá **trong** ngày D | Có ở S(D), không có ở S(D+1). `removed_1d` của D+1 đếm xe ở node của nó |
| R2 | `deleted_at` đúng `D 00:00 +07` | Vẫn có ở S(D): xe không bị xoá **trước** đầu ngày D (decision 006 mục 4). Biến mất từ D+1 |
| R3 | Tạo lại sau khoảng trống (có ít nhất một ngày vắng) | Ngày xuất hiện lại: `is_new = true`, `status_changed = false`, `unassigned_days` tính lại từ 0 (chuỗi cũ không nối tiếp). `added_1d` đếm xe |
| R4 | Khoảng vắng **ngắn hơn 7 ngày** | Xe có ở cả D−7 và D nên **không** tính vào `added_7d`/`removed_7d`, dù `is_new = true` trong tuần. Tổng `is_new` trong 7 ngày vì vậy có thể khác `added_7d`; đây là đúng định nghĩa tập, không phải lỗi. Generator tạo lại sau 2–4 ngày nên golden đã có tình huống này |
| R5 | Tạo lại dưới tenant khác | `removed` ở node cũ (ngày sau khi xoá), `added` ở node mới (ngày tạo lại); ở node tổ tiên chung cũng thấy removed rồi added vì có ngày xe vắng mặt |
| R6 | Xoá và tạo lại **trong cùng ngày** D | Snapshot chỉ thấy bản tin cuối (`deleted_at` NULL) nên xe liên tục: `is_new = false`, chuỗi `unassigned_days` nối tiếp. Snapshot theo ngày không phân biệt được việc xoá trong ngày; chấp nhận giới hạn này |
| R7 | Bản tin cũ hơn (`occurred_at` nhỏ hơn) đến sau bản tin xoá | Không "hồi sinh" xe: bản tin cuối chọn theo `occurred_at`, không theo thời điểm nhận. Bản tin xoá đến muộn cho ngày đã build thì áp dụng C1 |

## Fixture demo (chờ J2 xác nhận)

- **Ngày D = 2026-09-22:** ngày cuối cửa sổ golden J1 (2026-08-24 → 2026-09-22), cũng là ngày `J2DatabaseReplayTest` dùng.
- **Scope:** `vn.xanh_ha_noi` (có hai con `cau_giay`, `long_bien`, để kiểm tra không cộng cha/con) và `vn` cho số tổng.
- Correction telemetry muộn của J2 phải có `occurred_at` thuộc D này để dashboard Fleet/Telemetry cùng ngày thay đổi.
- Kiểm tra trước demo: `fleet_daily_rollup.total_vehicles = telemetry_daily_rollup.vehicles_total` tại D cho cả hai scope.

## Hệ quả

- Test T10 (Thứ Tư) dựng R1–R5 trên PostgreSQL và một ca cascade: sửa bản tin ngày D, chỉ chạy lại D thì D+1 sai; rebuild D..L thì khớp lần build sạch.
- Backfill (nhóm E) dùng C1/C3 để tính range mở rộng; dashboard Fleet dùng D/scope ở mục Fixture demo.

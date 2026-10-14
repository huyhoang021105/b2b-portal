# Contract dataset version dùng chung J1/J2 (tuần 5)

Một cơ chế duy nhất: port đọc `DatasetVersionReader.current(dataset, from, to)` trả `DatasetVersion`, gồm hai phần đọc trong cùng một câu SQL (cùng snapshot).

| Phần | Field | Nguồn | Đổi khi |
|---|---|---|---|
| Lifecycle | `runs`, `finishedRuns`, `lastChange`, `token()`, `rebuilding()` | `ops.job_run_log` | Mọi bước của job: start, SUCCESS, FAILED, backfill sửa log |
| Committed | `revision`, `committedAt` | `ops.dataset_revision` (V24) | Chỉ khi dữ liệu thực sự được ghi và transaction commit |

- `token()` và `rebuilding()` giữ nguyên hành vi cũ: cache key, cursor fingerprint và 503 khi đang RUNNING không đổi.
- `revision` là số lần ghi đã commit (cộng các ngày trong khoảng) và là **thứ duy nhất dùng để phát hiện dữ liệu đổi** (cache, ETag, so sánh). Nó chỉ tăng vì dòng ledger không bao giờ bị xoá.
- `committedAt` là lần ghi mới nhất, dùng cho `data_as_of`. Nó là **cận dưới** của thời điểm commit: lấy lúc ghi, không phải lúc commit. Trong một khoảng nhiều ngày, một lần ghi commit muộn có thể mang `committed_at` sớm hơn lần ghi ngày khác đã commit trước, nên `committedAt` đứng yên trong khi `revision` tăng. Không dùng `committedAt` một mình để phát hiện thay đổi.
- Không dùng thay `telemetry_revision` từng xe.
- Ngày chưa từng ghi: `revision = 0`, `committedAt = null` → metadata thể hiện chưa có dữ liệu, không giả thành mới.

## Ghi: `DatasetRevisionWriter.bump(dataset, day)`

- `dataset` = tên job ghi ra dữ liệu, khớp `ops.job_run_log.job_name` (vd. `fleet_daily_rollup`, `telemetry_daily_snapshot`).
- Phải gọi **bên trong** transaction ghi dữ liệu; không có transaction → `IllegalStateException`. Rollback thì revision không tăng.
- Upsert khóa dòng (dataset, day): hai writer cùng ngày chạy tuần tự, mỗi lần ghi một revision riêng. `committed_at = clock_timestamp()` lúc ghi (≤ thời điểm commit thật).
- Adapter: `PostgresDatasetRevisionWriter(jdbcTemplate)`; dùng cùng `DataSource` với writer để join transaction.
- Gọi `bump` là lệnh cuối trong transaction ghi. Khi writer chạy trong transaction ngoài (backfill), dòng (dataset, day) bị khóa đến khi bước backfill commit; writer khác cùng ngày chờ ở đó, giống như đã chờ ở lệnh DELETE dữ liệu.

## Phân việc

- J1 (MR này): V24, port/adapter, reader, `bump` trong 4 writer J1: `fleet_vehicle_snapshot`, `fleet_daily_rollup`, `org_daily_snapshot`, `user_daily_snapshot`. Golden replay 3 lần → revision 3.
- J2: gọi `bump` trong writer `telemetry_daily_snapshot`, `telemetry_daily_rollup`, `ops.request_log` (chỉ trong transaction thực sự ghi bảng) và Action List; điền `meta.revision`/`data_as_of` từ `revision`/`committedAt`.
- Migration: J1 dùng V24 (bảng này) và V25 (alert observation); J2 dùng từ V26.

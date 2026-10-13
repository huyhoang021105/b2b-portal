# Telemetry daily — query contract

Hai endpoint HTTP `/telemetry/daily` và `/telemetry/vehicles` dùng nền query/fixture dưới đây. Chưa tích hợp cache hoặc export Telemetry.
Daily là aggregate trực tiếp trên Fleet ngày đã chọn LEFT JOIN telemetry revision cao nhất, không đọc rollup tổ tiên cho SELF_ONLY; giữ nguyên schema/grain và writer hiện có.

- Ngày là ngày đo +07, kiểu LocalDate. Caller xác thực và resolve grants trước query; SELF_ONLY dùng `=`, subtree/GLOBAL dùng `<@` một node request.
- Fleet snapshot đúng ngày là tập xe/denominator, kể cả xe không có telemetry. Chọn revision cao nhất mỗi xe/ngày trước lọc tenant; cả Fleet và telemetry phải nằm trong scope. Latest nằm ngoài scope hoặc tenant NULL không cho đọc metric/revision/lineage, không fallback về revision cũ. Telemetry không có xe trong Fleet không được tính.
- MISSING gồm xe không có latest snapshot được phép đọc và snapshot ghi rõ MISSING. NULL ở một metric, PARTIAL, STALE hoặc trạng thái odometer NO_DATA/MISSING_START/MISSING_END không tự thành MISSING; list giữ nguyên enum của snapshot được đọc.
- `vehicles_reporting` đếm snapshot được phép đọc, kể cả status MISSING; `vehicles_silent` đếm xe không có snapshot được phép đọc. `vehicles_missing` theo định nghĩa MISSING ở trên, nên không đồng nhất silent. Reporting rate là tỷ lệ 0–1 làm tròn 4 chữ số, NULL khi total=0; avg SoH dùng metric không NULL, đơn vị %, cảnh báo SoH <80 và nhiệt độ >55°C.
- Không có Fleet trả số đếm 0/rate NULL, không khẳng định ngày đã build thành công. Có Fleet nhưng không có telemetry trả reporting rate 0 và avg SoH NULL.
- List sort vehicle_id ASC (BIGINT), keyset sau ID, page size 1–200 và một dòng lookahead. Filter status null đọc mọi xe; MISSING vẫn đọc xe không có snapshot. Revision/metric/lineage NULL khi không có snapshot; `telemetry_revision` là revision từng xe, không phải dataset build version.
- Mỗi HTTP request đọc grants, source versions và dữ liệu trong một transaction PostgreSQL REQUIRES_NEW, read-only, REPEATABLE READ. Daily và list là các snapshot riêng giữa request; cursor không giữ transaction mở xuyên các page.

## HTTP và cursor

- Bearer từ `REPORT_API_TOKENS`; không nhận caller/scope mode từ client. Token thiếu/sai → 401; thiếu grant hoặc vượt scope → 403. GLOBAL cũng phải chọn một node `scope_path`.
- Cả hai route bắt buộc `date=YYYY-MM-DD` và `scope_path`. `/telemetry/vehicles` có optional `data_status` theo enum (case-sensitive), `page_size` 1–200 (mặc định 50), `sort=VEHICLE_ID` (sort duy nhất) và `cursor` tối đa 512 ký tự. Không có `data_status` đọc mọi xe.
- `/telemetry/daily` trả `data` là object; `/telemetry/vehicles` trả `data` là list. JSON snake_case: `date`, `scope_path`, `vehicles_total`, `vehicles_reporting`, `vehicles_silent`, `vehicles_missing`, `reporting_rate` (0–1), `avg_soh_pct` (%), `vehicles_soh_below_80`, `vehicles_temp_alert`; vehicle có `vehicle_id`, `owning_tenant_path`, `telemetry_revision`, `data_status` và các metric/lineage như domain. NULL giữ nguyên, không đổi thành 0.
- Cursor dùng codec `KeysetCursor` chung: sort cố định `VEHICLE_ID`, last ID BIGINT; fingerprint bind date, requested scope, effective include-descendants, status và token của hai source job. Đổi page size được phép; đổi filter/policy/source version hoặc cursor sai → 422 và phải bắt đầu lại. Position không có chữ ký; client có thể đổi vị trí bên trong query được phép, quyền luôn kiểm tra lại ở DB.
- Source version dùng port `DatasetVersionReader` của J1 cho `fleet_vehicle_snapshot` và `telemetry_daily_snapshot`, đúng ngày đọc. Snapshot job start/finish/replay/backfill đổi cursor; job rollup hoặc ngày khác không đổi cursor. Bất kỳ source job RUNNING → list trả 503, cả page đầu; daily vẫn trả snapshot hiện có và `meta.rebuilding=true`.
- Các writer production qua pipeline/rebuild/backfill hiện ghi source job log. Sửa SQL trực tiếp không đổi job log nằm ngoài bảo đảm invalidation của cursor; không dùng cursor cũ sau seed/manual edit. Đây chưa phải content-version ledger.
- Tham số thiếu/sai, enum/sort position/cursor/page size sai → 422. Timeout statement 5 giây, transaction tối đa 15 giây hoặc DB unavailable → 503 đã sanitize. Không có DB không giả trả list rỗng. HTTP 200 dùng `Cache-Control: no-store`.

## Metadata

`meta` có `data_as_of`, `generated_at`, `revision`, `next_cursor`, `read_transaction_started_at`, `source_versions` và `rebuilding`. `next_cursor=null` khi hết list hoặc với daily. Hai source token đọc trong cùng transaction với dữ liệu:

```json
{"fleet_vehicle_snapshot":"1.1.1760320812345678","telemetry_daily_snapshot":"2.2.1760320812456789"}
```

Token là lifecycle của job (`runs.finishedRuns.lastChangeMicros`), gồm cả FAILED; không phải số lần build SUCCESS hoặc `telemetry_revision` từng xe. `data_as_of` và `revision` để null vì chưa có dataset committed-at ledger đúng contract đã chốt. Không thay bằng max revision hay timestamp job. `read_transaction_started_at` là timestamp PostgreSQL transaction thực; `generated_at` là lúc tạo response, cả hai không phải watermark commit.

Ví dụ: `GET /telemetry/vehicles?date=2026-09-22&scope_path=vn.xanh_ha_noi&data_status=MISSING&page_size=50`, kèm bearer token. Gửi `meta.next_cursor` của response vào request cùng filter để lấy page tiếp theo.

`TelemetryReportHttpIntegrationTest` chạy Spring Boot HTTP thật + PostgreSQL 15 riêng: auth/scope/revocation, BIGINT paging, NULL/rate/revision, cursor context/source changes, timeout/outage và race correction + thu hồi grant giữa đọc version và dữ liệu. Test race xác nhận read-only/REPEATABLE READ và response giữ version/dữ liệu cũ nhất quán; request sau bị từ chối vì grant đã thu hồi.

Fixture chỉ chạy trong PostgreSQL test riêng: ba scope mode, root khác/tenant gần tên, revision chuyển tenant, metric NULL/NO_DATA/MISSING, telemetry ngoài Fleet và bản tin khác ngày. Chưa kiểm chứng cache/benchmark/UAT hoặc thay dashboard hiện có.

# Telemetry daily — query contract

Hai endpoint HTTP `/telemetry/daily` và `/telemetry/vehicles` dùng nền query/fixture dưới đây. Đã tích hợp cache hai route bằng adapter Redis dùng chung; chưa có export Telemetry.
Daily là aggregate trực tiếp trên Fleet ngày đã chọn LEFT JOIN telemetry revision cao nhất, không đọc rollup tổ tiên cho SELF_ONLY; giữ nguyên schema/grain; writer ghi ledger cùng transaction với dataset.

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
- Cursor dùng codec `KeysetCursor` chung: sort cố định `VEHICLE_ID`, last ID BIGINT; fingerprint bind date, requested scope, effective include-descendants, status, token lifecycle và committed revision của hai source job. Đổi page size được phép; đổi filter/policy/source version hoặc cursor sai → 422 và phải bắt đầu lại. Position không có chữ ký; client có thể đổi vị trí bên trong query được phép, quyền luôn kiểm tra lại ở DB.
- Source version dùng port `DatasetVersionReader` của J1 cho `fleet_vehicle_snapshot` và `telemetry_daily_snapshot`, đúng ngày đọc. Snapshot job start/finish/replay/backfill đổi cursor; job rollup hoặc ngày khác không đổi cursor. Bất kỳ source job RUNNING → list trả 503, cả page đầu; daily vẫn trả snapshot hiện có và `meta.rebuilding=true`.
- Writer production qua pipeline/rebuild/backfill ghi ledger V24 của J1 và source job log. Sửa SQL trực tiếp không bump ledger/job log nằm ngoài bảo đảm invalidation; không dùng cursor/cache cũ sau manual edit.
- Tham số thiếu/sai, enum/sort position/cursor/page size sai → 422. Timeout statement 5 giây, transaction tối đa 15 giây hoặc DB unavailable → 503 đã sanitize. Không có DB không giả trả list rỗng. HTTP 200 dùng `Cache-Control: no-store`.

## Metadata

`meta` có `data_as_of`, `generated_at`, `revision`, `next_cursor`, `read_transaction_started_at`, `source_versions`, `source_revisions` và `rebuilding`. `next_cursor=null` khi hết list hoặc với daily. Hai source token đọc trong cùng transaction với dữ liệu:

```json
{"fleet_vehicle_snapshot":"1.1.1760320812345678","telemetry_daily_snapshot":"2.2.1760320812456789"}
```

Token là lifecycle của job (`runs.finishedRuns.lastChangeMicros`), gồm cả FAILED; không phải số lần build SUCCESS hoặc `telemetry_revision` từng xe. `source_revisions` là counter ledger từng nguồn. `revision` là tổng hai counter, một composite version tăng khi một nguồn commit build; không phải số lần build riêng Telemetry hoặc revision từng xe. `data_as_of` là max committed_at của hai nguồn đã biết, cận dưới thời điểm commit theo contract J1; null khi cả hai chưa có ledger. Source chưa có ledger trả counter 0, không giả thành đã build. Không thay bằng max telemetry revision hay timestamp job. `read_transaction_started_at` là timestamp PostgreSQL transaction thực; `generated_at` là lúc tạo response, cả hai không phải watermark commit.

Ví dụ: `GET /telemetry/vehicles?date=2026-09-22&scope_path=vn.xanh_ha_noi&data_status=MISSING&page_size=50`, kèm bearer token. Gửi `meta.next_cursor` của response vào request cùng filter để lấy page tiếp theo.

`TelemetryReportHttpIntegrationTest` chạy Spring Boot HTTP thật + PostgreSQL 15 riêng: auth/scope/revocation, BIGINT paging, NULL/rate/revision, cursor context/source changes, timeout/outage và race correction + thu hồi grant giữa đọc version và dữ liệu. Test race xác nhận read-only/REPEATABLE READ và response giữ version/dữ liệu cũ nhất quán; request sau bị từ chối vì grant đã thu hồi.

Fixture chỉ chạy trong PostgreSQL test riêng: ba scope mode, root khác/tenant gần tên, revision chuyển tenant, metric NULL/NO_DATA/MISSING, telemetry ngoài Fleet và bản tin khác ngày. Chưa benchmark hoặc kiểm chứng UAT; dashboard không đổi trong task này.

## Ledger của writer

- `telemetry_daily_snapshot`: bump cuối transaction mỗi lần executeSnapshot thành công, gồm empty/no-op build. `telemetry_revision` từng xe chỉ tăng khi source metrics thực sự đổi; replay không thêm revision xe.
- `telemetry_daily_rollup`: bump sau upsert trong executeRollup/save, cùng transaction. TransactionTemplate REQUIRED bảo vệ cả caller trực tiếp và join transaction backfill; rollback không tăng counter hoặc giữ dữ liệu ghi dở.
- Ledger V24 đã có trên develop; không thêm hoặc sửa migration. Revision Fleet dùng writer J1 đã merge.
- Read API lấy cả ledger, grants và rows từ một REPEATABLE READ snapshot. Cache hit vẫn đọc grants/versions ở DB và tạo read/generated timestamp mới, không replay metadata cũ.

## Cache hai endpoint và fallback

Cache dùng `ReportCache`/Redis adapter J1 cho `/telemetry/daily` và `/telemetry/vehicles`, không tạo cơ chế cache riêng.
Hai endpoint này đã đạt cache ≥2 API. Request hourly/top-errors cũng có cache/version từ V26; xem `docs/w5-j2-alerts-and-request-version.md`.

- Key schema `telemetry-v1` gồm endpoint, ngày, scope và effective include-descendants, token lifecycle **và revision của cả Fleet/Telemetry**. Vehicles thêm data_status, after vehicle ID đã decode/validate và page size. Caller có cùng effective scope được chia sẻ dữ liệu; quyền luôn resolve trước lookup.
- Cache chỉ chứa metric/page domain, không chứa token, grants, response metadata hoặc lỗi. Payload sai JSON/context trở thành miss, đọc query gốc và thay payload.
- Nếu một source revision=0 (seed chưa được ledger theo dõi), đọc DB và bỏ qua cache. Cần chạy writer nguồn để có counter thật; không tự gán ledger giả cho seed UAT.
- Nếu một source RUNNING, daily đọc DB với rebuilding=true; list 503 trước cache. Cursor cũ trước task hoặc khi source token/revision thay đổi → 422, tải lại từ trang đầu.
- Invalidation dùng counter bền vững trong transaction dữ liệu: trước commit, reader còn thấy version/dữ liệu cũ; sau commit key mới được dùng. Rollback giữ key cũ. Không phụ thuộc publish/event Redis thành công hoặc TTL để bảo đảm dữ liệu mới.
- Key cũ tự hết TTL; không quét/xóa toàn bộ Redis. Event eviction đang có của J1 chỉ là hỗ trợ dọn cache, không thay ledger.
- Redis timeout/mất kết nối → adapter shared trả miss, HTTP vẫn 200 khi DB khỏe. Recovery đọc key revision hiện tại, không phục vụ key trước correction.
- `Cache-Control: no-store` cho HTTP vẫn giữ; Redis là cache query nội bộ phía backend.

Cấu hình dùng chung: `REPORT_CACHE_ENABLED=false` mặc định; bật khi có Redis riêng cho môi trường.
`REDIS_HOST`, `REDIS_PORT`; `REDIS_TIMEOUT=200ms`, `REPORT_CACHE_TTL=PT10M`, `REPORT_CACHE_PAUSE=PT5S` là mặc định đã có.
Task không bật scheduler/cache trên UAT hoặc thay deploy values.

`TelemetryRevisionCacheIntegrationTest` dùng PostgreSQL 15 + Redis 7 riêng, gồm HTTP cold/warm hai route, grants/revocation,
keys cho status/page/position, correction không đổi job log, Fleet change, rollback, corrupt cache, Redis outage/recovery,
no-op/replay/concurrent writer và lỗi ledger rollback. Outage chỉ pause Redis test và luôn unpause trong finally.
Số đo HTTP A/B/C và Redis fallback/recovery khi ingest còn chạy có ở `bench/result-w5-j2.json`, cách tái lập ở `bench/README-w5-j2.md`. Assertion timeout của integration test không được dùng làm kết quả benchmark.

### Projection MV (tuần 5)

Khi `REPORT_TELEMETRY_MV=true`, `meta.projection` là `mv_telemetry_vehicle` nếu source vector khớp, ngược lại `raw`. MV trả counter/watermark của lần refresh đã commit; raw giữ composite Fleet/Telemetry revision. `source_revisions` và `source_versions` tiếp tục mô tả nguồn trong cùng read snapshot. Không so sánh revision giữa hai projection như một sequence duy nhất. Cursor/cache gắn projection version; khi refresh/fallback làm context đổi, client đọc lại page đầu. Latest ngoài scope vẫn bị che, không fallback revision cũ. Xem `docs/w5-j2-telemetry-projection-export.md`.

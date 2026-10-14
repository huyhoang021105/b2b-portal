# Telemetry MV và Parquet tuần 5

V27 tạo `rpt.mv_telemetry_vehicle`: một row/ngày/vehicle trong Fleet, nối latest Telemetry revision toàn cục trước scope. View giữ riêng Fleet owner và Telemetry owner; API vẫn áp predicate cho cả hai và che metric/revision/job ID nếu latest nằm ngoài scope. Không lấy revision cũ để lấp khoảng trống. SELF_ONLY/subtree/GLOBAL giữ policy của API hiện có.

## MV và metadata

Mặc định `REPORT_TELEMETRY_MV=false`. Khi bật, listener refresh sau SUCCESS đã commit của `fleet_vehicle_snapshot` hoặc `telemetry_daily_snapshot`, qua dispatcher chung. REFRESH CONCURRENTLY có unique index và advisory lock; rows, vector Fleet/Telemetry và revision MV commit trong một transaction REPEATABLE READ riêng. Refresh lỗi không làm job nguồn rollback; API đọc raw khi view chưa sẵn sàng.

Mỗi lần đọc kiểm tra vector hiện tại trong cùng snapshot với grant/rows. View chỉ được dùng khi cả hai nguồn có ledger, vector khớp và không RUNNING; correction/backfill commit làm view cũ mất hiệu lực ngay, không chờ cache TTL hay event. Nếu view stale, đọc raw và trả metadata raw. Writer SQL trực tiếp phải tăng ledger trong cùng transaction, đúng contract chung.

`meta.projection` cho biết `raw` hay `mv_telemetry_vehicle`. Với raw, `revision` là tổng Fleet + Telemetry counter và watermark là max committed_at của nguồn. Với MV, dùng counter/watermark của MV đã commit; `source_revisions` vẫn chứa hai counter nguồn được đọc. Không so sánh revision số giữa hai projection như một sequence duy nhất. Cache/cursor gắn nguồn, lifecycle và projection version; refresh có thể làm cursor MV cũ bị từ chối, cần đọc lại page đầu. `telemetry_revision` trên vehicle vẫn là revision metric, không phải counter build.

Refresh một lần bằng runner operator; DB credential phải thuộc backend có quyền REFRESH và ghi ledger:

```bash
java -jar app.jar --spring.main.web-application-type=none --jobs.run.exit=true \
  --reports.telemetry.refresh-once=true
```

MV chưa có source ledger (dữ liệu dựng trước V24) tiếp tục fallback. Operator cần build/replay đúng khoảng bằng pipeline đã được giao trước khi bật MV/export; không sửa history hay tạo watermark giả. Không bật MV hay chạy job UAT từ MR này.

## Parquet có scope

Runner J2 riêng, giữ runner Fleet của J1. Chỉ operator có DB credentials được chạy; `caller` là identity được operator chỉ định để thu hẹp export, không phải cơ chế đăng nhập cho người dùng HTTP. Caller bắt buộc có grant đang active; kiểm tra trong cùng snapshot với rows/version/lineage. Không có endpoint public để chọn tùy ý caller hoặc đường dẫn file.

```bash
java -jar app.jar --spring.main.web-application-type=none --jobs.run.exit=true \
  --export.telemetry.day=2026-09-22 --export.telemetry.caller=7005 \
  --export.telemetry.scope=vn.xanh_ha_noi --export.telemetry.dir=build/export \
  --export.telemetry.datasets=telemetry_daily_snapshot,telemetry_daily_rollup
```

Hai dataset là projection báo cáo: snapshot tương ứng danh sách vehicle của API, mỗi Fleet vehicle một row và latest Telemetry hoặc MISSING; rollup tương ứng tổng hợp daily cho đúng một scope/mode của caller. Không dump mọi revision hoặc mọi row ancestor trong bảng rollup (tránh double count/subtree với SELF_ONLY). Snapshot bỏ VIN, biển số và tên người. Reader luôn dùng raw, không phụ thuộc view có bật hay chưa.

Giới hạn: 100.000 vehicle, 64 MiB, transaction 60s/soft deadline 55s, từng SQL 5s. Nguồn chưa có version hoặc đang RUNNING bị từ chối. File có tên UUID để tránh ghi đè giữa hai export; viết `.tmp`, publish Parquet rồi manifest atomically, lỗi dọn file tạm. Manifest có ngày, scope/mode, rows, source counter, watermark, job_run_ids, schema và SHA-256. Đọc manifest trước khi sử dụng file; schema/grain/NULL/units ở data dictionary J2.

`TelemetryProjectionExportIntegrationTest` kiểm tra raw = MV ở ba mode, latest ngoài scope bị che, source commit/rollback, race correction khi reader giữ snapshot, export typed round-trip bằng kết nối DuckDB reader riêng, checksum, metadata, lineage và grant/RUNNING rejection. File mẫu sinh trên stack kiểm thử riêng rồi dọn; không seed/reset database đang demo.

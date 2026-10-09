# Request hourly — log, lineage và backfill tuần 4

Request rollup tính lại từ `ops.request_log`, upsert theo grain giờ/component/route/category.
Mỗi execution theo giờ/ngày có run `request_hourly_rollup`; INSERT và UPDATE gán `job_run_id`
về run đó. KPI và grain giữ nguyên khi replay; lineage của rollup hiện tại chuyển về lần rebuild mới.
Không sửa migration: cột `job_run_id` đã tồn tại từ V16.

## Đường chạy

- `RequestHourlyRollupService` dùng `JobExecution` và `JobRunRecorder`; metadata có from/to/timezone.
- `buildDay(D)` đọc `[D 00:00, D+1 00:00)` theo `Asia/Ho_Chi_Minh`, không lấy ngày từ UTC.
- Pipeline Spring chạy request sau các job snapshot ngày, dưới khóa `report-write-pipeline`.
  Scheduler, one-shot runner và pipeline replay dùng cùng pipeline được cấu hình này.
- `POST /internal/jobs/requests/backfill`, body `{"from":"2026-09-22","to":"2026-09-23"}`,
  header Bearer từ `BACKFILL_TOKEN` và `Idempotency-Key`; job `pipeline` cũng bao gồm request.
- Job `requests` độc lập Fleet/D−1: không cần snapshot xe, không mở rộng cascade Vehicle.
- Backfill vẫn log operation/step/ngày, giữ khóa chung, timeout từng step và resume cùng key.
  Step SUCCESS và dữ liệu commit cùng transaction; data run chỉ SUCCESS sau commit.
- Log run commit riêng; SQL lỗi/rollback giữ FAILED, dữ liệu và lineage cũ không bị đổi một phần.

## Kiểm chứng

`RequestHourlyLineageIntegrationTest` dùng PostgreSQL 15/Flyway thật và bean Spring thật:
ba lần rebuild cùng KPI, key retry không thêm execution, biên ngày HCM, lineage đúng run SUCCESS,
SQL lỗi giữ dữ liệu cũ, resume giữ step đã commit, rollback transaction ngoài giữ log FAILED,
scheduler/replay tranh khóa với backfill, HTTP 401/403 và audit actor từ server.
`J2DatabaseReplayTest` bổ sung assert lineage request bên cạnh replay ba lần.

Trên máy local có WARP, dùng network test riêng như hướng dẫn `docs/w4-tuesday.md`:

```bash
docker network create --subnet 169.254.116.0/24 b2b-j2-request-lineage-test
TESTCONTAINERS_RYUK_DISABLED=true TESTCONTAINERS_HOST_OVERRIDE=127.0.0.2 \
  W4_TEST_NETWORK=b2b-j2-request-lineage-test ./gradlew test
docker network rm b2b-j2-request-lineage-test
```

Chỉ dọn network/container của lượt test; không stop app/DB demo hoặc ngắt WARP.

```sql
SELECT r.bucket_hour,r.component,r.total_requests,r.job_run_id,l.status,l.target_date,l.metadata
FROM rpt.request_hourly_rollup r LEFT JOIN ops.job_run_log l ON l.run_id=r.job_run_id;
```

Triển khai app mới chưa tự sửa lineage NULL của báo cáo cũ: cần lệnh backfill được phê duyệt
với nguồn request còn đầy đủ. Không chạy rebuild dữ liệu demo để kiểm thử thay cho DB riêng.

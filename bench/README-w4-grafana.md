# Demo J2 bằng Grafana — stack riêng

Fleet dùng `day` và `scope`. Hai dashboard J2 dùng time picker (+07), `scope` và `compare_scope`; chọn khoảng chứa D để diễn tập. Telemetry tổng quan lấy ngày mới nhất trong khoảng; request lọc chính xác thời điểm, percentile tính từ request gốc. Error Case là trạng thái hiện tại, lọc lần xuất hiện cuối trong khoảng chọn. Thiếu mẫu giữ NULL; `reporting_rate` 0–1 dùng percentunit, SoH 0–100 dùng percent. Chi tiết: `docs/w5-j2-grafana-time-scope.md`.

## Chuẩn bị và diễn tập

Dùng một project/volume riêng; không chạy fixture hoặc reset trên DB/demo đang dùng. Cần Docker Compose hỗ trợ `!override`.

```bash
export BACKFILL_TOKEN="$(python3 -c 'import uuid; print(uuid.uuid4())')"
export ERROR_CASE_WRITE_TOKEN="$(python3 -c 'import uuid; print(uuid.uuid4())')"
export REPORT_READ_TOKEN="$(python3 -c 'import uuid; print(uuid.uuid4())')"
export REPORT_API_TOKENS="${REPORT_READ_TOKEN}:7005"
export W4_TEST_SUBNET=169.254.110.0/24
# Build app hiện tại; PostgreSQL/Grafana nằm trong cùng project riêng.
docker compose -p b2b-w4-grafana-demo -f compose.w4-test.yml -f compose.w4-grafana.yml up -d --build postgres app grafana
docker compose -p b2b-w4-grafana-demo -f compose.w4-test.yml -f compose.w4-grafana.yml port app 8080
docker compose -p b2b-w4-grafana-demo -f compose.w4-test.yml -f compose.w4-grafana.yml port grafana 3000
```

Đặt URL app theo port vừa in; giữ cùng `run-id` trong cả năm phase. D mặc định là hôm qua tại Asia/Ho_Chi_Minh; demo vào ngày khác phải seed lại D mới.

Hai API đọc yêu cầu bearer token và `scope_path`. Mapping trên dùng user 7005 có grant seed cho scope demo local; UAT cần principal/grants phù hợp do team cấu hình. `REPORT_READ_TOKEN` chỉ dành cho script; `REPORT_API_TOKENS` chỉ inject backend. Grafana đọc PostgreSQL trực tiếp, không cần token API.

```bash
python3 bench/demo_w4.py --url http://127.0.0.1:APP_PORT --run-id demo-20261008 --phase baseline > /tmp/w4-baseline.json
# Mở Telemetry, chọn Absolute time range chứa D trong JSON và scope vn.xanh_ha_noi.cau_giay; lưu ảnh/SQL trước.
python3 bench/demo_w4.py --url http://127.0.0.1:APP_PORT --run-id demo-20261008 --phase correction > /tmp/w4-correction.json
python3 bench/demo_w4.py --url http://127.0.0.1:APP_PORT --run-id demo-20261008 --phase replay > /tmp/w4-replay.json
python3 bench/demo_w4.py --url http://127.0.0.1:APP_PORT --run-id demo-20261008 --phase lifecycle > /tmp/w4-lifecycle.json
python3 bench/demo_w4.py --url http://127.0.0.1:APP_PORT --run-id demo-20261008 --phase backfill > /tmp/w4-backfill.json
```

Baseline được tạo trong buổi diễn tập rồi correction cũng nhận tại D+1; không sửa giờ tiếp nhận của server để giả baseline nhận ngày D. Trước/sau phải giữ snapshot revision 1 nguyên cả lineage; revision 2 làm SoH 90→70, nhiệt 35→60, số cảnh báo 0→2. Reporting rate vẫn 100%. Replay cùng event/command không thêm revision/job; phase lifecycle ACK/assign/note dùng UUID idempotency và credential riêng. Phase backfill là lệnh mới có audit/run IDs.

Chạy `bench/check_w4_correction.sql` trong DB project riêng với `-v day=D -v vehicle_id=9100001`: rollup/lineage mismatches phải 0. Lưu thêm raw `occurred_at/created_at`, snapshot trước/sau, job metadata, Error Case audit và ảnh ba dashboard. Không log credential hoặc đưa token vào URL Grafana.

Reset bằng cách xóa đúng project test sau khi lưu bằng chứng:

```bash
docker compose -p b2b-w4-grafana-demo -f compose.w4-test.yml -f compose.w4-grafana.yml down -v
```

## Nghiệm thu đã chạy

Ngày 08/10/2026 trên app develop `8b7b61c`, PostgreSQL 15, Grafana OSS 10.4.0: cả năm phase pass; correction đo D=07/10 nhận 08/10, revision 1 nguyên vẹn, revision 2 duy nhất, replay idempotent, SQL mismatches 0. Grafana thật hiển thị 90%→70%/0→2; Fleet và Operations thực thi datasource queries không lỗi. `demo-w4-result.json` giữ event/run IDs và digest ảnh; ảnh/log/SQL đầy đủ nằm trong artifact ngoài Git. Run này bao gồm V21/MR 75 và bản readiness từ MR 77.

Full suite trên develop `8b7b61c`: 178 test Java pass, không skip. `DashboardScopeIntegrationTest` đã pass trên PostgreSQL thật: SQL của cả 16 panel, scope/ngày khác không lẫn, spike 02:00 +07, p50/p95 từ nhiều route/component, TIMEOUT status 0, NULL và loại cả RESOLVED/WONT_FIX. Không thay test DB bằng ảnh.

Định dạng biến/query theo [Grafana variable syntax](https://grafana.com/docs/grafana/latest/visualizations/dashboards/variables/variable-syntax/) và [PostgreSQL query editor](https://grafana.com/docs/grafana/latest/datasources/postgres/query-editor/).

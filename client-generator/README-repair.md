# Đồng bộ dữ liệu telemetry local

`push` và `export` dùng cùng cửa sổ 30 ngày: 24/08–22/09/2026, seed 42. `CLIENT_DAYS` trong Compose mặc định 30; `--days` cho phép cửa sổ ngắn khi test. `--telemetry-only` chỉ gửi telemetry. Delivery lỗi kết thúc khác 0 nên Compose không chạy jobs khi nguồn chưa ACK đủ.

Database demo cũ có thể chỉ nhận 5 ngày telemetry và chứa rollup nạp trực tiếp. Cần rebuild bằng pipeline để snapshot/rollup cùng dải ngày, có job log và lineage thực.

Sau khi build image app từ code hiện tại:

```bash
python3 client-generator/repair_local_telemetry.py --job-image b2b-intern-app
```

Script tự sao lưu database bằng `pg_dump` vào thư mục `/tmp/b2b-telemetry-backup-*`, chỉ gửi các event ID thiếu, giữ nguyên event đã nhận kể cả khi fixture mới khác giá trị. Nó chạy toàn pipeline 30 ngày qua one-shot runner có ShedLock, áp dụng migration còn thiếu và ghi job log. Không cần token API vận hành cho one-shot. Script không sửa trạng thái Error Case; các báo cáo Fleet/Org/User được build lại cùng ngày để đồng bộ phụ thuộc.

`rebuild.log` nằm cạnh backup. Nếu ingest/job lỗi, script dừng; giữ backup/log để xử lý và chạy lại sau khi lỗi/lease được giải quyết. Các step đã commit vẫn có dữ liệu/log, không coi cả dải là một transaction.

Kiểm chứng bằng `verify_telemetry.sql`: đủ ngày nguồn, không thiếu/thừa snapshot/rollup, lineage trỏ tới step SUCCESS đúng ngày, KPI khớp snapshot mới nhất và mẫu số khớp Fleet. `reporting_rate` được đối soát theo precision NUMERIC(5,2) hiện có. Ngoài ra script kiểm tra checksum các raw telemetry event cũ để phát hiện thay đổi nguồn.

Chạy riêng đối soát:

```bash
docker exec -i b2b-postgres psql -U b2b_portal -d b2b_portal -At \
  -v ON_ERROR_STOP=1 -v from_day=2026-08-24 -v to_day=2026-09-22 \
  < client-generator/verify_telemetry.sql
```

Tất cả số lỗi phải bằng 0. Dữ liệu báo cáo nằm ở `rpt.telemetry_*`, raw nằm ở `ops.ingest_event`; schema nguồn `telemetry` được giữ nguyên.

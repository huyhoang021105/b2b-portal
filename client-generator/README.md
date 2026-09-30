# client-generator

| File | Của ai | Sinh gì |
|---|---|---|
| `client_generator.py` | J2 (+ J1: bản tin fleet trong `--mode push`, bench nhiều client) | `telemetry.ping`, `ops.error`, bench B1 |
| `fleet_generator.py` | J1 | `vehicle.state.changed` 30 ngày + `ground_truth_fleet.json` + `ground_truth_vehicle_snapshot.csv` |
| `identity_generator.py` | J1 | Driver, user, membership, role, log đăng nhập (`seed_reference.sql` = migration V15) + `ground_truth_identity.json` |

## Fleet (J1)

Contract bản tin: `docs/decisions/007`. Định nghĩa chỉ số trong đáp án: `docs/decisions/006` mục 4.

```bash
# Sinh đáp án (mặc định: seed 42, 30 ngày từ 2026-08-24, 200 xe, giờ +07:00)
python3 client-generator/fleet_generator.py

# Ghi thêm luồng bản tin ra JSON lines (để nạp DB khi test)
python3 client-generator/fleet_generator.py --events-out /tmp/fleet_events.jsonl

# Kiểm tra tất định: chạy lại cùng seed phải ra đúng file đã commit
python3 client-generator/fleet_generator.py --output /tmp/gt.json && cmp /tmp/gt.json client-generator/ground_truth_fleet.json && echo OK
```

Tình huống nào cũng chỉnh được bằng tham số, không phải sửa code (`--help` để xem đủ):

| Tham số | Mặc định | Tình huống |
|---|---|---|
| `--new` | 20 | Xe mới giữa kỳ |
| `--deleted` / `--recreated` | 10 / 3 | Xe bị xoá giữa kỳ / xoá rồi tạo lại cùng `id` |
| `--long-unassigned` | 8 | Xe không có driver ≥ 9 ngày liên tục |
| `--moves` | 6 | Xe chuyển từ node REGION xuống tenant con |
| `--p-flap` | 0.01 | Hai bản tin trong cùng ngày, chỉ bản cuối được tính |
| `--dup-rate` | 0.02 | Gửi lại trùng `event_id` |
| `--bad-status-rate` | 0 | Bản tin có `status` lạ, không được tính |

`ground_truth_fleet.json` gồm:
- `metadata`: tham số và cửa sổ ngày.
- `scenarios`: danh sách xe thực sự rơi vào từng tình huống, đọc ngược lại từ snapshot để chứng minh các tình huống có xảy ra.
- `fleet_daily_rollup`: một dòng cho mỗi (ngày, node tenant), kể cả node có 0 xe.

Ba cột driver (`total_drivers`, `drivers_active`, `drivers_unassigned`) nằm ở `ground_truth_identity.json`, xem phần Identity bên dưới.

Phần đáp án được tính **chỉ từ danh sách bản tin**, độc lập với phần mô phỏng, nên nó phản ánh đúng định nghĩa chứ không phản ánh cách sinh dữ liệu.

`ground_truth_vehicle_snapshot.csv` (luôn được ghi) là đáp án `rpt.vehicle_daily_snapshot` đủ 30 ngày, một dòng cho mỗi (ngày, xe). Ô trống = NULL. Ba cột cuối `branch_path`, `has_active_driver`, `organization_id` được thêm sau, nên code đọc theo vị trí 8 cột đầu vẫn chạy.

## Identity và driver (J1)

Quy tắc đáp án: `docs/decisions/008` mục "Dữ liệu mock và đáp án". Dùng lại tenant 1–7 và org 11/12 của V13. Driver id 5001..5400 khớp `driver_id` trong bản tin xe, nên **`--seed` phải giống `fleet_generator.py`**.

```bash
# Sinh seed SQL + đáp án (đọc snapshot xe từ fleet_generator cùng seed)
python3 client-generator/identity_generator.py

# Kiểm tra tất định
python3 client-generator/identity_generator.py --output /tmp/id.json --sql-out /tmp/seed.sql \
  && cmp /tmp/id.json client-generator/ground_truth_identity.json \
  && cmp /tmp/seed.sql client-generator/seed_reference.sql && echo OK
```

`seed_reference.sql` được copy nguyên thành `src/main/resources/db/migration/V15__seed_reference_identity_drivers.sql` (test `ReferenceSeedIntegrationTest` kiểm tra hai file giống hệt nhau). **Sau khi V15 đã merge thì không sinh lại nữa**: muốn đổi dữ liệu mock thì tạo migration mới.

`ground_truth_identity.json` gồm:
- `metadata`: tham số, cửa sổ ngày, số dòng mỗi bảng trong seed.
- `scenarios`: từng tình huống kèm id user/driver/org thực sự xảy ra. Generator dừng với lỗi nếu có tình huống nào rỗng: user tạo giữa kỳ, đăng nhập lần đầu giữa kỳ, chưa từng đăng nhập, đổi tenant/org, membership hết hạn, role được gán/thu hồi/hết hạn, email không có `@` hoặc tên miền viết hoa, chỉ có `LOGIN_FAILED`, org mới giữa kỳ, org chưa có tenant, driver bắt đầu/kết thúc hiệu lực giữa kỳ.
- `fleet_daily_rollup_drivers`: 3 cột driver cho mỗi (ngày, node).
- `org_daily_snapshot`, `user_daily_snapshot`: một dòng cho mỗi (ngày, org) và (ngày, user).

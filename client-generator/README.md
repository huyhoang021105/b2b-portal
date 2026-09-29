# client-generator

| File | Của ai | Sinh gì |
|---|---|---|
| `client_generator.py` | J2 (+ J1: bản tin fleet trong `--mode push`, bench nhiều client) | `telemetry.ping`, `ops.error`, bench B1 |
| `fleet_generator.py` | J1 | `vehicle.state.changed` 30 ngày + `ground_truth_fleet.json` |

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

Ba cột driver (`total_drivers`, `drivers_active`, `drivers_unassigned`) không có trong đáp án, xem decision 005 Q1.

Phần đáp án được tính **chỉ từ danh sách bản tin**, độc lập với phần mô phỏng, nên nó phản ánh đúng định nghĩa chứ không phản ánh cách sinh dữ liệu.

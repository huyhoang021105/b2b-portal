# Demo Tuần 4 — Đối soát dashboard Fleet với SQL (J1, plan-w4 T13)

Dashboard: Grafana `http://localhost:3000` → thư mục *B2B Portal* → *B2B Portal - Fleet & Organization Overview*
(uid `b2b-fleet-overview`). Hai biến ở đầu trang:

| Biến | Nguồn giá trị | Mặc định demo (decision 009, mục Fixture demo) |
|---|---|---|
| `day` | `SELECT DISTINCT snapshot_date FROM rpt.fleet_daily_rollup` | `2026-09-22` (ngày cuối cửa sổ golden) |
| `scope` | `SELECT tenant_path FROM rpt.dim_tenant` | `vn.xanh_ha_noi` (có 2 con `cau_giay`, `long_bien`) |

Mọi query chèn biến bằng `${var:sqlstring}`: Grafana đặt giá trị trong nháy đơn và escape, rồi SQL ép kiểu
`CAST(... AS date)` / `CAST(... AS ltree)`. Giá trị lạ (kể cả sửa trên URL) chỉ làm query lỗi kiểu, không chèn được SQL.

## 1. Số đúng tại D = 2026-09-22

Nguồn: `client-generator/ground_truth_fleet.json`. Đã đối chiếu với stack local ngày 08/10 và khớp từng ô.

| scope | total | op | maint | retired | assigned | unassigned | >7d | +1d | −1d | +7d | −7d |
|---|---|---|---|---|---|---|---|---|---|---|---|
| `vn` | 193 | 157 | 22 | 14 | 168 | 25 | 4 | 0 | 0 | 6 | 1 |
| `vn.xanh_ha_noi` | 95 | 73 | 10 | 12 | 87 | 8 | 0 | 0 | 0 | 3 | 0 |

Kiểm tra bất biến trên dashboard: `op + maint + retired = total`, `assigned + unassigned = total` (DB cũng có CHECK).

## 2. SQL đối soát (chạy trong `psql`)

```bash
docker exec -it b2b-postgres psql -U b2b_portal -d b2b_portal
```

```sql
-- Panel "Tổng số xe", "Xe theo trạng thái", "Xe đã có / chưa có tài xế", "... quá 7 ngày", "Xe tăng / giảm", "Chi tiết theo đơn vị con"
SELECT scope_path, total_vehicles, operational_count, maintenance_count, retired_count,
       assigned_count, unassigned_count, unassigned_over_7d, added_1d, removed_1d, added_7d, removed_7d
FROM rpt.fleet_daily_rollup
WHERE snapshot_date = DATE '2026-09-22' AND scope_path <@ 'vn.xanh_ha_noi'
ORDER BY scope_path;

-- Panel "Đối chiếu số xe: báo cáo đội xe và dữ liệu thiết bị": phải ra 0 dòng (decision 006 §5.1)
SELECT f.scope_path, f.total_vehicles, t.vehicles_total
FROM rpt.fleet_daily_rollup f
LEFT JOIN rpt.telemetry_daily_rollup t USING (snapshot_date, scope_path)
WHERE f.snapshot_date = DATE '2026-09-22' AND f.total_vehicles IS DISTINCT FROM t.vehicles_total;

-- Tính lại total từ snapshot xe, không qua rollup: phải bằng total_vehicles
SELECT count(*) FROM rpt.vehicle_daily_snapshot
WHERE snapshot_date = DATE '2026-09-22' AND owning_tenant_path <@ 'vn.xanh_ha_noi';

-- Lineage: mọi dòng của ngày mang run_id của lần SUCCESS cuối (panel "Lineage")
SELECT DISTINCT r.job_run_id, l.status, l.started_at
FROM rpt.fleet_daily_rollup r JOIN ops.job_run_log l ON l.run_id = r.job_run_id
WHERE r.snapshot_date = DATE '2026-09-22';
```

## 3. Kịch bản demo J1 (khoảng 4 phút)

1. **Số đúng:** mở dashboard ở D/scope mặc định, đọc 4 ô KPI và so với bảng mục 1. Đổi scope sang `vn` rồi so tiếp.
   Đối chiếu thêm qua Report API (cần `REPORT_API_TOKENS="demo-global:7036,demo-branch:7005"` cho service `app`):
   ```bash
   export TOKEN_GLOBAL=demo-global TOKEN_BRANCH=demo-branch
   curl -s -H "Authorization: Bearer $TOKEN_GLOBAL" \
     "localhost:8080/reports/fleet-overview?date=2026-09-22&scope_path=vn" | jq '.data[0].total_vehicles, .meta'
   # 193 và meta.data_as_of / revision của lần build ngày đó
   curl -s -o /dev/null -w "%{http_code}\n" -H "Authorization: Bearer $TOKEN_BRANCH" \
     "localhost:8080/reports/fleet-overview?date=2026-09-22&scope_path=vn"     # 403: quyền chỉ ở cau_giay
   ```
2. **Chạy lại không đổi số (T1):** gọi replay API cho đúng D, rồi refresh. KPI giữ nguyên, panel *Lineage* có thêm một
   lượt run mới.
   ```bash
   curl -s -X POST localhost:8080/internal/jobs/pipeline/replay \
     -H "Authorization: Bearer $BACKFILL_TOKEN" -H 'Content-Type: application/json' \
     -d '{"from":"2026-09-22","to":"2026-09-22"}'
   ```
   Cần `JOBS_REPLAY_ENABLED=true` và `BACKFILL_TOKEN` đặt cho service `app` (xem README mục Deploy).
3. **Xe xoá giữa kỳ / tạo lại (T10):** chạy test `VehicleRecreateIntegrationTest` và giải thích các ca R1–R6 của
   decision 009. Trên dashboard, chọn một ngày có cột "Bớt so với hôm trước" > 0 trong bảng *Chi tiết theo đơn vị con* để chỉ minh hoạ.
4. **Cascade (C1):** nói theo test `lateEventNeedsCascadeToLastDay`: chỉ chạy lại D thì D+1 sai, chạy lại D..L
   thì khớp lần build sạch.

## 4. Lưu ý

- Số ở mục 1 lấy từ golden dataset, nên chỉ đúng khi stack dựng từ seed mặc định (`docker compose up` trên volume
  trống). Bench chạy chung DB làm lệch số, vì vậy bench dùng stack `compose.w4-test.yml` riêng.
- Biểu đồ xu hướng lọc theo `snapshot_date` (30 ngày tới ngày đang chọn). Khung thời gian mặc định của dashboard
  cố định 2026-08-24 → 2026-09-22 cho khớp dữ liệu seed; chọn ngày ngoài khung thì nới khung thời gian ra.

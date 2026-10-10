# D1_UNASSIGNED_SPIKE — Xe chưa gán driver quá 7 ngày tăng vọt

**Bắn khi:** 2 ngày liên tiếp `unassigned_over_7d` của một scope ≥ 20 xe vượt median 7 ngày trước ít nhất
max(3, ⌈5% tổng xe⌉). Đóng sau 2 ngày bình thường, cooldown 2 ngày. Scope là `scope_path`.

**Ảnh hưởng:** không phải lỗi số liệu mà là tín hiệu vận hành: xe đứng không có tài xế. Cột liên quan:
`rpt.fleet_daily_rollup.unassigned_over_7d`, `rpt.vehicle_daily_snapshot.unassigned_days`.

## Kiểm tra

```sql
-- Xe nào kéo số lên, ở chi nhánh nào
SELECT branch_path, vehicle_id, unassigned_days, status
FROM rpt.vehicle_daily_snapshot
WHERE snapshot_date = :day AND owning_tenant_path <@ CAST(:scope AS ltree) AND unassigned_days > 7
ORDER BY unassigned_days DESC;
```
1. Số có thật không: `unassigned_days` tăng đều 1 mỗi ngày (chuỗi liên tục, decision 009) hay nhảy vọt?
   Nhảy vọt sau một lần replay thì có thể là cascade chưa chạy hết D..L.
2. Có phải bản tin gán driver bị trễ không: xem `ops.ingest_event` của các xe đó gần đây.

## Xử lý

- Bản tin trễ: sau khi tới đủ, replay D..L. Alert tự đóng sau 2 ngày đúng.
- Thật sự thiếu tài xế: báo vận hành đội xe của scope đó, kèm danh sách `vehicle_id`. Không gửi tên hay số điện thoại tài xế.

**Đóng khi:** 2 ngày liên tiếp số trở lại dưới ngưỡng. **Nâng mức:** alert mở quá 5 ngày.

**Giới hạn:** rule không bắt được tăng **từ từ** (docs/alerts/metrics.md, giới hạn 1). Xem trend trên dashboard Fleet.

# D2_REMOVED_SPIKE — Số xe bị xoá trong ngày bất thường

**Bắn khi:** `removed_1d` của một scope ≥ 20 xe đạt max(3, ⌈3% tổng xe ngày D−1⌉). Bắn ngay ngày đó, đóng sau 1
ngày bình thường. `removed_1d` NULL (chưa có D−1) không bao giờ bắn.

**Ảnh hưởng:** `total_vehicles` giảm đột ngột. Mọi tỷ lệ theo tổng xe đổi theo. Nếu xoá nhầm thì báo cáo các
ngày sau đều sai cho tới khi xe được tạo lại (decision 009 R3: xe tạo lại sẽ mang `is_new = true`).

## Kiểm tra

```sql
-- Xe có ở D-1 mà không có ở D
SELECT p.vehicle_id, p.branch_path, p.status
FROM rpt.vehicle_daily_snapshot p
LEFT JOIN rpt.vehicle_daily_snapshot d ON d.snapshot_date = :day AND d.vehicle_id = p.vehicle_id
WHERE p.snapshot_date = CAST(:day AS date) - 1 AND p.owning_tenant_path <@ CAST(:scope AS ltree) AND d.vehicle_id IS NULL;
```
1. Hỏi vận hành có **kế hoạch thanh lý** không. Rule không phân biệt được xoá theo kế hoạch với xoá nhầm, vì nguồn
   không có lý do xoá (metrics.md, giới hạn 2).
2. Các xe có cùng thời điểm `deleted_at` trong `ops.ingest_event` không? Cùng một phút thường là thao tác hàng loạt.

## Xử lý

- Theo kế hoạch: ghi chú vào ticket. Alert tự đóng ngày hôm sau.
- Xoá nhầm: bên nguồn tạo lại xe (cùng `vehicle_id`), rồi replay D..L. Dự kiến `is_new = true` và `added_1d` tăng
  ở ngày tạo lại.

**Đóng khi:** ngày kế tiếp `removed_1d` dưới ngưỡng. **Nâng mức:** từ 10% tổng xe của scope trở lên, hoặc nhiều region cùng lúc.

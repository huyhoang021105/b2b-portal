# D3_FLEET_TELEMETRY_MISMATCH — Lệch tổng số xe J1–J2

**Bắn khi:** job telemetry rollup đã SUCCESS cho ngày D nhưng `fleet_daily_rollup.total_vehicles` khác
`telemetry_daily_rollup.vehicles_total` cùng ngày và scope, hoặc thiếu hẳn dòng telemetry. Nếu job telemetry
chưa chạy thì rule im lặng (đó là việc của F1–F3). Bắn ngay, không cooldown.

**Ảnh hưởng:** hai dashboard ra hai con số khác nhau cho cùng một câu hỏi. Đây là lỗi chặn trần mức 3 cho **cả
J1 và J2** (03-cach-cham-diem). Ưu tiên cao nhất trong các rule dữ liệu.

## Kiểm tra

```sql
SELECT snapshot_date, CAST(scope_path AS text), f.total_vehicles, t.vehicles_total
FROM rpt.fleet_daily_rollup f FULL JOIN rpt.telemetry_daily_rollup t USING (snapshot_date, scope_path)
WHERE snapshot_date = :day AND f.total_vehicles IS DISTINCT FROM t.vehicles_total;

-- Thứ tự chạy: telemetry rollup phải chạy SAU vehicle snapshot cùng ngày (decision 006 §5.2)
SELECT job_name, status, started_at, finished_at FROM ops.job_run_log
WHERE target_date = :day AND job_name IN ('fleet_vehicle_snapshot', 'fleet_daily_rollup', 'telemetry_daily_rollup')
ORDER BY started_at;
```
Nguyên nhân thường gặp:
- Vehicle snapshot được replay nhưng telemetry rollup của cùng ngày thì không. Decision 009 C4 yêu cầu chạy lại
  cả telemetry rollup trong cascade.
- Hai bên đọc định nghĩa "xe có mặt ngày D" khác nhau.

## Xử lý

Replay pipeline cho D..L, vì pipeline chạy đúng thứ tự §5.2 và gồm cả telemetry rollup. Nếu vẫn lệch thì so định
nghĩa với J2 trước khi sửa code. Ghi kết luận vào decision.

**Đóng khi:** lần đánh giá sau thấy hai số bằng nhau. **Nâng mức:** ngay lập tức, báo cả J2.

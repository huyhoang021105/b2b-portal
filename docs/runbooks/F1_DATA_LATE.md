# F1_DATA_LATE — Dữ liệu báo cáo trễ quá SLA

**Bắn khi:** sau 04:00 (02:00 + SLA 2 giờ, `Asia/Ho_Chi_Minh`) mà job chưa có lần SUCCESS cho D−1, **dù đã có
lần chạy** (RUNNING hoặc FAILED). Nếu chưa có lần chạy nào thì đó là việc của F3. Scope là tên job.

**Ảnh hưởng:** dashboard và API vẫn trả số của D−2. Mọi cột `rpt.*` của D−1 chưa có. `data_as_of` cũ hơn 1 ngày.

## Kiểm tra

```sql
SELECT job_name, target_date, status, started_at, finished_at, duration_ms, error_message
FROM ops.job_run_log WHERE target_date >= current_date - 2 ORDER BY started_at DESC LIMIT 30;
```
`curl -s localhost:8080/_meta/freshness` để xem `status`, `last_success_date`, `data_age_hours` từng job.

1. Còn dòng `RUNNING` lâu hơn 10 phút (lease của `report-write-pipeline`): owner có thể đã chết. Xem log app
   (`report pipeline started run=...`) và `ops.shedlock` (`lock_until`).
2. Có dòng `FAILED`: xem `error_message`. Thường gặp là `missing snapshot for <ngày>`: một ngày trước đó chưa build.
3. Pipeline SUCCESS nhưng một step chưa có dòng: kiểm tra step đó đã được bật trong pipeline chưa.

## Xử lý

- Thiếu ngày trước: replay từ ngày thiếu tới D−1 theo thứ tự (README mục Quy ước chung).
- Owner chết giữa chừng: đợi hết lease, **không xoá** dòng `ops.shedlock` còn hiệu lực, rồi replay D−1.
- Lỗi lặp lại: chuyển sang runbook F2.

**Đóng khi:** lần đánh giá sau thấy D−1 đã SUCCESS. **Nâng mức:** quá 08:00 vẫn chưa có dữ liệu.

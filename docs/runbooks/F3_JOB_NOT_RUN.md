# F3_JOB_NOT_RUN — Pipeline đến giờ không chạy

**Bắn khi:** sau 02:30 (`Asia/Ho_Chi_Minh`) mà `report_write_pipeline` chưa có **lần chạy nào** (kể cả RUNNING)
cho D−1. Đây là rule vắng mặt (absence): nó bắt được lỗi mà mọi rule dựa trên dữ liệu đều im lặng, vì không có
dữ liệu mới thì không có gì để so. Chỉ bắn cho job gốc. Các step con không bắn lặp lại.

**Ảnh hưởng:** như F1. Ngoài ra, nếu không ai để ý, các ngày sau cũng không chạy.

## Kiểm tra

1. App có đang sống không: `curl -s localhost:8080/health/live`, `docker compose ps`.
2. Scheduler có bật không: `JOBS_SCHEDULER_ENABLED=true` trên ít nhất một replica, cron `0 0 2 * * *`.
3. Khoá có bị giữ không:
   ```sql
   SELECT name, lock_until, locked_at, locked_by FROM ops.shedlock;
   ```
4. Log quanh 02:00: `report scheduler skipped ... lock_busy` hoặc `retry budget exhausted`.

## Xử lý

- App chết hoặc scheduler tắt: khởi động lại hoặc bật scheduler, rồi replay D−1.
- Khoá bị giữ bởi một owner đã chết: đợi `lock_until` trôi qua (tối đa 10 phút), **không xoá tay**, rồi replay.

**Đóng khi:** có lần chạy cho D−1. Nếu lần chạy đó lỗi thì F2 tiếp quản. **Nâng mức:** quá 04:00 (F1 cũng sắp bắn).

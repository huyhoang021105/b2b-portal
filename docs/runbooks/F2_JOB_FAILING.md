# F2_JOB_FAILING — Job lỗi 2 lần liên tiếp

**Bắn khi:** job có từ 2 lần `FAILED` kể từ lần `SUCCESS` gần nhất (ở bất kỳ ngày nào). Một lần lỗi đơn lẻ không
bắn: scheduler tự retry trong 30 phút. Scope là tên job.

**Ảnh hưởng:** ngày đang lỗi không có dữ liệu. Các ngày sau cũng bị chặn, vì job J1 cần D−1 (decision 008):
lỗi lan dần theo từng ngày cho tới khi sửa.

## Kiểm tra

```sql
SELECT target_date, status, started_at, error_message
FROM ops.job_run_log WHERE job_name = :job ORDER BY started_at DESC LIMIT 10;
```
Đọc log app theo `traceId` của lần chạy. Log có cấu trúc, không chứa payload.

| `error_message` | Nguyên nhân thường gặp | Việc làm |
|---|---|---|
| `missing snapshot for D` | D chưa build | Replay từ D |
| `vehicle N: tenant_path is not in rpt.dim_tenant` | Xe trỏ tới tenant chưa có trong dimension | Chạy `dim_tenant_refresh` (đầu pipeline), kiểm tra `identity.tenant` |
| `pipeline execution budget exceeded` | Dải ngày quá dài so với lease | Chia nhỏ dải ngày |
| Lỗi kết nối / timeout | DB quá tải hoặc chết | Kiểm tra `/health/ready`, tài nguyên DB |

## Xử lý

Sửa nguyên nhân rồi replay ngày lỗi và các ngày sau (D..L). Không sửa tay bảng `rpt.*`.

**Đóng khi:** có một lần SUCCESS mới. **Nâng mức:** lỗi ở ngày thứ 2 liên tiếp.

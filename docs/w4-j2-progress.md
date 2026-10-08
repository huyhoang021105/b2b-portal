# Tiến độ J2 — kiểm tra 08/10/2026

Nguồn trạng thái là Git/code, test PostgreSQL và pipeline; bảng baseline trong plan chưa phản ánh đầy đủ các MR đã merge.

| Phần | Trạng thái và bằng chứng |
|---|---|
| Scheduler, khóa chung, lifecycle/SLA/quyền/audit | Đã merge vào develop; V19/V20. |
| Telemetry immutable correction qua ingest | MR 72 đã merge; giữ revision và lineage cũ, replay không thêm revision; rebuild D có metadata. |
| Backfill audit/idempotency/resume | MR 73 đã merge; pipeline chung, log operation/step, cascade và lease. |
| B1 chạy được trên runner không có Python | MR 74 đã merge, pipeline 1590905 thành công. |
| Tenant isolation và giữ raw khi consumer lỗi | MR 75 đang mở, pipeline 1592269 thành công; chứa V21 và replay Error Case. Chưa thuộc develop/demo. |
| Kill batch 40% chưa commit + resume | Đã code và chạy PostgreSQL/container thật: rollback, bảo toàn step đã commit, resume cùng command, khớp lần chạy sạch. Nhánh `test/j2/w4-batch-recovery-evidence`. |
| B1 steady/outage tách riêng | Hai mode đã đo và đối soát DB, cả hai mất/trùng/unexpected/pending = 0; xem `bench/README-w4.md` và `bench/result-w4.json`. |
| Grafana và demo correction | Nhánh riêng `fix/j2/w4-grafana-demo-scope`: sửa ba dashboard chọn ngày/scope; integration test chạy SQL dashboard thật trên PostgreSQL. Hướng dẫn và bằng chứng nghiệm thu nằm cùng nhánh đó. |

Các thay đổi recovery/Grafana được tách thành hai nhánh để review độc lập. Không phát sinh migration mới trong hai nhánh này.

## Việc còn để chốt tuần và bàn giao DevOps

- Review/merge MR 75; thống nhất V21 với J1 trước khi chốt dải migration. V21 chỉ triển khai cùng phiên bản app tương ứng, sau backup và trên môi trường nghiệm thu trước; không áp riêng lên DB demo đang chạy app cũ.
- Đưa hai nhánh bổ sung lên MR nhỏ (mỗi MR ≤400 dòng) và lấy pipeline của chính phiên bản cuối; giữ `build/w4-artifacts/` trong CI.
- Review chéo J1–J2 và nghiệm thu Fleet/cascade 30 ngày thuộc J1; không coi test dùng job của J1 là thay thế phần review của J1.
- Nộp tổng ca dữ liệu ác ý từ review thực, số pass/fail và giới hạn. Chưa có mẫu số đủ để khẳng định mức Strong ≥80%; B1 cũng chưa chứng minh nhanh hơn Tuần 2 trên cùng workload.
- Chạy đối soát/liên track và diễn tập trên phiên bản tích hợp cuối sau merge; xác nhận lịch demo/nghiệm thu với Mentor.

Backend task Thứ Tư đã có code và test; chưa nên báo toàn bộ tuần 4 hoặc migration handoff đã chốt vì MR 75 và nghiệm thu tích hợp còn pending.

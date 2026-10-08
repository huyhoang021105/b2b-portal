# Tiến độ J2 — kiểm tra 08/10/2026

Nguồn trạng thái là Git/code, test PostgreSQL và pipeline; bảng baseline trong plan chưa phản ánh đầy đủ các MR đã merge.

| Phần | Trạng thái và bằng chứng |
|---|---|
| Scheduler, khóa chung, lifecycle/SLA/quyền/audit | Đã merge vào develop; V19/V20. |
| Telemetry immutable correction qua ingest | MR 72 đã merge; giữ revision và lineage cũ, replay không thêm revision; rebuild D có metadata. |
| Backfill audit/idempotency/resume | MR 73 đã merge; pipeline chung, log operation/step, cascade và lease. |
| B1 chạy được trên runner không có Python | MR 74/MR 77 đã merge; develop `8b7b61c`, pipeline 1602374 chạy đủ 177 test pass, không skip. |
| Tenant isolation và giữ raw khi consumer lỗi | MR 75 đã merge vào develop `8b7b61c`; chứa V21 và replay Error Case. Hai nhánh bổ sung đã tích hợp phiên bản này. |
| Kill batch 40% trong transaction + resume | Đã code và chạy PostgreSQL/container thật: rollback, bảo toàn step đã commit, resume cùng command, khớp lần chạy sạch. Nhánh `test/j2/w4-batch-recovery-evidence`. |
| B1 steady/outage tách riêng | Full suite 179 test Java + 8 Python pass trên develop `8b7b61c`; hai mode đã đo và đối soát DB, cả hai mất/trùng/unexpected/pending = 0; xem `bench/README-w4.md` và `bench/result-w4.json`. |
| Grafana và demo correction | Nhánh riêng `fix/j2/w4-grafana-demo-scope`: sửa ba dashboard chọn ngày/scope; integration test chạy SQL dashboard thật trên PostgreSQL. Hướng dẫn và bằng chứng nghiệm thu nằm cùng nhánh đó. |

Các thay đổi recovery/Grafana được tách thành hai nhánh để review độc lập. Không phát sinh migration mới trong hai nhánh này.

## Việc còn để chốt tuần và bàn giao DevOps

- MR 75 đã merge; xác nhận dải V1–V21 với J1/DevOps trước khi chốt migration handoff. V21 chỉ triển khai cùng phiên bản app tương ứng, sau backup và trên môi trường nghiệm thu trước; không áp riêng lên DB demo đang chạy app cũ.
- Đưa hai nhánh bổ sung lên MR nhỏ (mỗi MR ≤400 dòng) và lấy pipeline của chính phiên bản cuối; giữ `build/w4-artifacts/` trong CI.
- Review chéo J1–J2 và nghiệm thu Fleet/cascade 30 ngày thuộc J1; không coi test dùng job của J1 là thay thế phần review của J1.
- Nộp tổng ca dữ liệu ác ý từ review thực, số pass/fail và giới hạn. Chưa có mẫu số đủ để khẳng định mức Strong ≥80%; B1 cũng chưa chứng minh nhanh hơn Tuần 2 trên cùng workload.
- Đã diễn tập correction/lifecycle trên DB test V21 và đo lại B1; xác nhận lịch demo/nghiệm thu với Mentor.

Backend task Thứ Tư đã có code và bằng chứng trên develop sau MR 75/MR 77; chốt tuần 4/handoff còn cần merge hai nhánh bổ sung, review chéo và nghiệm thu.

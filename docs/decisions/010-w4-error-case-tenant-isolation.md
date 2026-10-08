# Error Case: tenant isolation và lưu raw độc lập

- Fingerprint chứa tenant; lookup và unique partial index dùng `(tenant_path, fingerprint)`.
- Raw ingest commit riêng bằng `REQUIRES_NEW`. Case, event ledger và audit commit trong transaction khác.
- Payload nghiệp vụ lỗi hoặc thiếu SLA không làm mất raw: ledger lưu `FAILED` với mã lý do, không lưu exception/payload.
- Replay đọc raw đã lưu, không tin payload/tenant/type của request trùng ID. `APPLIED` và `IGNORED` không xử lý lại.
- P1 nâng severity của P3/P2; deadline có thể rút ngắn theo first occurrence, không kéo dài hạn đang mở.
- Outbox chấp nhận `FAILED` không phân biệt hoa thường, vẫn yêu cầu `retry_count > retry_limit`.
- SLA case mới tính từ first occurrence theo plan; event đến muộn có thể đã quá hạn. Reopen tính từ received_at.
- `error_stats.fingerprints_count` của fixture cũ đếm nhóm nguyên nhân chưa có tenant, không phải số case sau V21.

## Migration và recovery

V21 sửa count/timestamps của case có ledger nhiều tenant, giữ ID và audit cũ.
Event bị gán nhầm chuyển thành `FAILED/TENANT_ISOLATION_REPAIR`, bỏ liên kết case cũ.
Case cùng tenant được đổi fingerprint; cached command của case bị trộn được sửa count/timestamps.
Audit `REPAIR` ghi việc đối soát và replay; audit `EVENT` cũ giữ nguyên.
Case seed không có tenant/ledger không thể suy nguồn chắc chắn và được giữ riêng.

Sau khi deploy schema và ứng dụng mới, dùng `BACKFILL_TOKEN` gọi:

```text
POST /internal/jobs/error-cases/replay?limit=1000
Authorization: Bearer <BACKFILL_TOKEN>
```

Endpoint xử lý từng event, trả attempted/handled/failed. Có thể tiếp tục sau gián đoạn:
ledger bỏ qua event đã hoàn tất; event chưa xử lý và FAILED được chọn lại.
FAILED được xoay về cuối hàng theo handled_at để không chặn backlog mới.
Payload sai vẫn FAILED; sửa cấu hình SLA/persistence trước khi retry các lỗi tương ứng.
Raw đã có nhưng chưa có ledger cũng được replay. Audit ghi mỗi lần áp dụng thành công.

## Kiểm chứng

Test PostgreSQL thật bao gồm đồng thời hai tenant, retry sau lỗi audit, payload sai,
thiếu SLA, outer transaction rollback, nâng severity và upgrade V20 → V21 với audit cũ.
Endpoint replay kiểm tra 401/403 và replay lần hai không tăng count.

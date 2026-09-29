# 007 — Contract bản tin `vehicle.state.changed` (J1)

- **Trạng thái:** Đã chốt (J1), chờ J2 review
- **Ngày:** 2026-09-29
- **Căn cứ:** chung/06 mục 3 (bản tin của J1 gồm `{event_id, occurred_at, tenant_path, vehicle_id, status, sync_status, driver_id, deleted_at}`), envelope chung ở decision 004 mục 3, cách tính snapshot ở decision 006 mục 4

## 1. Nguyên tắc

- **Mỗi bản tin mang trạng thái đầy đủ của xe tại `occurred_at`**, không phải phần thay đổi (delta). Muốn biết trạng thái ngày D thì chỉ cần bản tin cuối cùng trước hết ngày D; không phải cộng dồn, và mất một bản tin ở giữa cũng không làm sai các ngày sau.
- Envelope giữ nguyên như decision 004. Các trường riêng của xe nằm trong `payload`.
- Gửi trùng `event_id` thì ingest bỏ qua (`ON CONFLICT (event_id) DO NOTHING`), trả 200.

## 2. Envelope

```json
{
  "event_id": "7d9f1c1e-2b4a-4f0e-9a51-3c0b6f1d2e11",
  "occurred_at": "2026-09-15T08:12:00+07:00",
  "event_type": "vehicle.state.changed",
  "tenant_path": "vn.xanh_ha_noi.long_bien",
  "payload": {
    "vehicle_id": 1003,
    "vin": "RLLV5K2B9R0001003",
    "license_plate": "30A-123.45",
    "model_code": "VF_E34",
    "organization_id": 11,
    "status": "MAINTENANCE",
    "status_reason": "Bảo dưỡng định kỳ",
    "lock_state": "UNLOCKED",
    "sync_status": "LINKED",
    "driver_id": null,
    "deleted_at": null
  }
}
```

| Trường envelope | Bắt buộc | Quy tắc |
|---|---|---|
| `event_id` | Có | UUID. Client sinh tất định từ seed, để chạy lại ra cùng ID |
| `occurred_at` | Có | ISO-8601 có offset. Là thời điểm trạng thái có hiệu lực, không phải thời điểm gửi |
| `event_type` | Có | Đúng chuỗi `vehicle.state.changed` |
| `tenant_path` | Có | = `owning_tenant_path` của xe tại `occurred_at`. Định dạng theo decision 006 mục 1 |

## 3. Payload

| Trường | Kiểu JSON | Bắt buộc | Chuyển vào snapshot | Ghi chú |
|---|---|---|---|---|
| `vehicle_id` | số nguyên | Có | `vehicle_id` | Giống `biz.vehicle.id` (BIGINT). **Không** gửi dạng chuỗi (decision 006 mục 5) |
| `vin` | chuỗi | Có | `vin` | 17 ký tự |
| `license_plate` | chuỗi / null | Không | `license_plate` | |
| `model_code` | chuỗi / null | Không | `model_code` | |
| `organization_id` | số / null | Không | `organization_id` | Dùng để lấy `org_display_name` tại ngày snapshot |
| `status` | chuỗi | Có | `status` | `OPERATIONAL`, `MAINTENANCE`, `RETIRED`. Giá trị khác là bản tin lỗi (xem mục 6) |
| `status_reason` | chuỗi / null | Không | `status_reason` | |
| `lock_state` | chuỗi / null | Không | `lock_state` | `LOCKED`, `UNLOCKED`, `UNKNOWN` |
| `sync_status` | chuỗi / null | Không | `sync_status` | `LINKED`, `RELATED_ONLY`, `CONFLICT`, `DETACHED` |
| `driver_id` | số / null | Không | `driver_id`, `has_active_driver` | null = xe không có tài xế tại `occurred_at` |
| `deleted_at` | chuỗi ISO-8601 / null | Không | quyết định xe có mặt trong snapshot hay không | Khác null = xe bị gỡ khỏi hệ thống tại thời điểm đó |

**Các cột snapshot được suy ra, không nằm trong bản tin:**
- `country_code` là label đầu của `tenant_path`.
- `owning_tenant_id` lấy từ `rpt.dim_tenant` theo `tenant_path`.
- `branch_path` là node tổ tiên có `org_unit_type = 'BRANCH'`.
- `org_display_name` lấy từ `identity.organization`.
- `driver_display` lấy từ `biz.driver.full_name`.
- `unassigned_days`, `is_new`, `status_changed` tính theo decision 006 mục 4.

## 4. Các tình huống bắt buộc client phải sinh

Theo sổ tay J1 tuần 2, 30 ngày, seed cố định, 200 xe:

| Tình huống | Cách thể hiện bằng bản tin |
|---|---|
| Xe đổi trạng thái | Bản tin mới với `status` khác |
| Xe mới giữa kỳ | Bản tin đầu tiên của `vehicle_id` có `occurred_at` rơi vào giữa kỳ |
| Xe bị xoá giữa kỳ | Bản tin có `deleted_at` khác null. Sau đó không còn bản tin nào của xe |
| Xe bị xoá rồi tạo lại cùng `id` | Sau bản tin có `deleted_at`, thêm bản tin mới có `deleted_at = null`. Ngày xuất hiện lại tính `is_new = true` |
| Xe chưa gán driver quá 7 ngày | Chuỗi ≥ 8 ngày liên tiếp mà bản tin cuối mỗi ngày đều có `driver_id = null` |
| Xe đổi sang tenant con | Bản tin mới với `tenant_path` khác, cùng `vehicle_id` |
| Bản tin trùng | Gửi lại đúng `event_id` cũ. Ingest bỏ qua |
| Bản tin đến muộn | `occurred_at` thuộc ngày trước nhưng gửi sau. Snapshot ngày đó chạy lại phải ra số mới |

## 5. Ràng buộc với J2

- `vehicle_id` trong `telemetry.ping` của J2 dùng **cùng tập 200 ID số nguyên** này, để `rpt.telemetry_daily_snapshot` join được với `rpt.vehicle_daily_snapshot`.
- Cây tenant mà client dùng là cây cố định, dùng chung cho cả hai client, để hai rollup có cùng tập `scope_path` (decision 006 mục 5.1). Hiện `identity.tenant` sau Flyway còn rỗng: phải nạp cây này vào trước khi client đẩy bản tin (việc của Phase 1, client sinh dữ liệu).

## 6. Việc còn lại (không thuộc MR này)

- Ingest hiện chỉ kiểm tra envelope, chưa kiểm tra `payload` theo từng `event_type`. Cần thêm bước kiểm tra các trường bắt buộc và giá trị enum ở bảng mục 3, sai thì trả 422, để bản tin lỗi không vào `ops.ingest_event`.

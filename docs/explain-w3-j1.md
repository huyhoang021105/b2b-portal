# EXPLAIN tuần 3 (J1): partition snapshot xe và index cho job snapshot

- **Migration:** V17 (partition `rpt.vehicle_daily_snapshot` theo tháng), V18 (2 index trên `ops.ingest_event`)
- **Quyết định:** decision 008 D3, Phase 6
- **Cách đo:** `bench/explain/run_w3_explain.sh`. Script dựng DB riêng `b2b_explain_w3` trong container Postgres của compose, không đụng dữ liệu dev.

## 1. Chạy lại

```bash
docker compose up -d postgres                         # chỉ cần Postgres, không cần build app
bench/explain/run_w3_explain.sh                       # 100k xe x 30 ngày (vài phút)
VEHICLES=20000 DAYS=10 bench/explain/run_w3_explain.sh   # bản nhanh
```

Kết quả đầy đủ nằm ở `bench/explain/out/w3-before.txt` và `w3-after.txt`. Cuối script in bảng tóm tắt: thời gian, buffers, index được dùng, và số partition bị quét.

**Dữ liệu:**
- Cây tenant 221 node, `rpt.vehicle_daily_snapshot` 100k xe × 30 ngày (khoảng 3 triệu dòng, `fleet_seed_volume.sql`).
- `ops.ingest_event` khoảng 2,6 triệu dòng (`w3_seed_events.sql`): 1,1 triệu bản tin `vehicle.state.changed` (mỗi xe một bản trước kỳ, sau đó cứ 3 ngày một bản), cộng 1,5 triệu `telemetry.ping` làm nhiễu.
- Bản tin được ghi **theo thứ tự thời gian**, như luồng thật.

**Trước:** migration V1–V16 (bỏ V13, V15 là seed mock; V16 là partition `ops.request_log` của J2). **Sau:** thêm V17 + V18, rồi `ANALYZE`. Worker song song tắt ở cả hai lần, để kế hoạch so sánh được với nhau.

## 2. Kết quả

> Chưa đo. Chạy script rồi điền từ bảng tóm tắt; không điền số ước lượng.

| Query | Trước: thời gian / buffers / index | Sau: thời gian / buffers / index | Partition bị quét (sau) |
|---|---|---|---|
| `snapshot_read`: đọc bản tin của job snapshot, D = 10/09 | | | — |
| `snapshot_one_day`: 1 ngày snapshot | | | kỳ vọng 1 (`y2026m09`) |
| `snapshot_d_d1_d7`: D, D-1, D-7 (rollup) | | | kỳ vọng 1 (cả 3 ngày đều thuộc tháng 9) |
| `events_one_day`: bản tin 1 ngày, mọi loại | | | — |
| `occurred_at_correlation` | | | — |

## 3. Đọc kết quả thế nào

**V18a, `idx_ingest_event_vehicle_state_last`** (partial + expression):
- Khoá index trùng đúng `ORDER BY` của câu `DISTINCT ON` (`vehicle_id`, `occurred_at DESC`, `event_id DESC`), nên các dòng đi ra đã sắp xếp sẵn. Kỳ vọng: plan **trước** có `Sort` trên toàn bộ bản tin xe (có thể tràn ra đĩa, thấy `temp read/written`); plan **sau** không còn `Sort`, thay bằng `Index Scan using idx_ingest_event_vehicle_state_last`.
- Chỉ index dòng `vehicle.state.changed`, nên 1,5 triệu dòng telemetry không làm index to ra.
- **Giá phải trả:** mọi INSERT bản tin xe phải cập nhật thêm index này. Ngoài ra DB từ chối bản tin xe có `vehicle_id` không phải số, vì biểu thức được tính ngay lúc ghi. Contract vốn coi bản tin như vậy là lỗi (decision 007).

**V18b, `idx_ingest_event_occurred_at_brin`:**
- BRIN chỉ lưu min/max `occurred_at` cho mỗi 128 block, nên rất nhỏ (vài chục KB so với hàng chục MB của B-tree).
- Nó chỉ lọc được khi dòng nằm trên đĩa gần theo thứ tự thời gian, tức là `correlation` gần 1. Bench ghi theo thứ tự nên kỳ vọng `events_one_day` dùng `Bitmap Index Scan on idx_ingest_event_occurred_at_brin`.
- **Giới hạn cần nói rõ:** client demo (`client_generator.py --mode push`) **xáo trộn** bản tin trước khi gửi, nên trên dữ liệu demo `correlation` gần 0 và planner sẽ (đúng) không dùng BRIN. Kiểm bằng câu `occurred_at_correlation` trên DB demo.

**V17, partition theo tháng:**
- Mọi job và query đều lọc `snapshot_date` theo 1 hoặc vài ngày. Sau partition, plan chỉ quét partition của tháng đó (partition pruning). Kỳ vọng `snapshot_one_day` quét đúng 1 partition thay vì cả bảng.
- `SnapshotPartitionMigrationTest` cũng kiểm tra pruning trên DB test: plan có `y2026m09`, không có `y2026m08` hay `default`.
- Lợi ích lâu dài: tháng cũ có thể detach hoặc lưu trữ riêng mà không cần `DELETE` hàng triệu dòng.
- Partition có sẵn tới 12/2027. Tháng ngoài khoảng này rơi vào `DEFAULT`; việc tạo trước các tháng tiếp theo là của tuần 4.

## 4. Số liệu không đổi sau partition

Mọi golden test (`VehicleSnapshotGoldenTest`, `FleetDailyRollupGoldenTest`, `OrgDailySnapshotGoldenTest`, `UserDailySnapshotGoldenTest`) chạy qua toàn bộ migration, tức là **trên bảng đã partition**, và vẫn phải khớp đáp án. `SnapshotPartitionMigrationTest` chứng minh V17 giữ nguyên các dòng có sẵn trước khi partition.

# EXPLAIN tuần 3 (J1): partition snapshot xe và index cho job snapshot

- **Migration:** V17 (partition `rpt.vehicle_daily_snapshot` theo tháng), V18 (BRIN trên `ops.ingest_event.occurred_at`)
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

Đo ngày 2026-10-02, 100k xe × 30 ngày (`run_w3_explain.sh`, cả hai phía đã `VACUUM ANALYZE`). Plan đầy đủ: `bench/explain/out/w3-before.txt`, `w3-after.txt`.

| Query | Trước (V1–V16) | Sau (+ V17, V18) | Plan sau |
|---|---|---|---|
| `snapshot_read`: đọc bản tin của job snapshot, D = 10/09 | 5.594 ms, đọc 80.623 trang, sort tràn đĩa | 5.957 ms, đọc 50.960 trang, sort tràn đĩa (≈203 MB) | Bitmap qua **BRIN** rồi sort; **không dùng** `idx_ingest_event_vehicle_state_last` |
| `snapshot_one_day`: 1 ngày snapshot | 38,2 ms, 2.061 trang | 40,8 ms, 2.067 trang | Chỉ quét `vehicle_daily_snapshot_y2026m09` (pruning) |
| `snapshot_d_d1_d7`: D, D-1, D-7 (rollup) | 23,8 ms, 248 trang | 23,3 ms, 264 trang | Index Only Scan, chỉ `y2026m09` |
| `events_one_day`: bản tin 1 ngày, mọi loại | **627,7 ms**, đọc 18.700 trang | **12,6 ms**, đọc 4 trang (4.227 trong cache) | Bitmap qua `idx_ingest_event_occurred_at_brin` |
| `occurred_at_correlation` | 1,000 | 1,000 | Dữ liệu bench ghi theo thứ tự thời gian |

**Kết luận theo số đo:**
- **BRIN (V18) có hiệu quả rõ:** lọc bản tin theo 1 ngày nhanh hơn khoảng 50 lần, số trang phải đọc từ đĩa gần như về 0.
- **Partition (V17) giữ nguyên tốc độ đọc 1 ngày** (38 → 41 ms, 24 → 23 ms): các query vốn đã có index `(snapshot_date, status)` nên không chậm. Lợi ích đo được là **pruning** (plan chỉ chạm partition tháng 9); lợi ích chính là vận hành: tháng cũ detach/lưu trữ được mà không phải `DELETE` hàng triệu dòng.
- **Index partial + expression (đo trong bench) không được planner dùng.** Điều kiện `occurred_at < D+1` khớp phần lớn bản tin xe (700k dòng), nên đọc theo thứ tự index (truy cập ngẫu nhiên) đắt hơn đọc tuần tự rồi sort. `snapshot_read` không nhanh hơn (5,6 → 6,0 s). Kỳ vọng ở mục 3 dưới đây **không đúng** với dữ liệu này. Vì vậy index này đã được **bỏ khỏi V18**.
- Lần đo đầu (chỉ `ANALYZE`, chưa `VACUUM`) cho partition chậm hơn 2–10 lần. Lý do là các dòng vừa chép sang chưa có visibility map, không dùng được Index Only Scan. Đã sửa script; khi chạy V17 trên DB thật nên `VACUUM ANALYZE rpt.vehicle_daily_snapshot` ngay sau đó.

## 3. Đọc kết quả thế nào

**`idx_ingest_event_vehicle_state_last`** (partial + expression, **đã bỏ khỏi V18 sau khi đo**):
- Khoá index trùng đúng `ORDER BY` của câu `DISTINCT ON` (`vehicle_id`, `occurred_at DESC`, `event_id DESC`), nên các dòng đi ra đã sắp xếp sẵn. Kỳ vọng ban đầu: plan **sau** không còn `Sort`, thay bằng `Index Scan using idx_ingest_event_vehicle_state_last`. **Thực tế đo được (mục 2): planner không dùng index này** vì query đọc phần lớn bảng; xem kết luận ở mục 2.
- Chỉ index dòng `vehicle.state.changed`, nên 1,5 triệu dòng telemetry không làm index to ra.
- **Giá phải trả:** mọi INSERT bản tin xe phải cập nhật thêm index này. Ngoài ra DB từ chối bản tin xe có `vehicle_id` không phải số, vì biểu thức được tính ngay lúc ghi. Contract vốn coi bản tin như vậy là lỗi (decision 007).

**V18, `idx_ingest_event_occurred_at_brin`:**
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

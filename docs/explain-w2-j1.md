# EXPLAIN trước/sau cho 2 index của báo cáo Fleet — Track J1

- Migration: `V11__rpt_fleet_rollup_indexes.sql`
- Chạy lại toàn bộ phép đo: `bench/explain/run_fleet_explain.sh`
- Plan đầy đủ: `bench/explain/out/before.txt`, `bench/explain/out/after.txt`
- Dữ liệu đo: **dữ liệu giả** do `bench/explain/fleet_seed_volume.sql` sinh ra. Gồm 100.000 xe × 30 ngày (khoảng 2,97 triệu dòng snapshot), cây tenant 221 node (`vn` → 20 org → 10 branch mỗi org), và 365 ngày rollup × 221 scope (80.665 dòng). Script chạy trong database riêng `b2b_explain`, không đụng dữ liệu dev.

## 1. Hai query được đo

| Query | Dùng ở đâu | Điều kiện lọc |
|---|---|---|
| `fleet_rollup` | `PostgresFleetDailyRollupQueryAdapter` (Phase 2), API `/reports/fleet-overview` | Với mỗi node scope: `snapshot_date = D AND owning_tenant_path <@ scope`. Ngoài ra đọc D-1 và D-7 để tính added/removed |
| `fleet_trend` | Báo cáo "Trend số xe theo ngày / tuần" trong contract (API tuần 5) | `scope_path = X AND snapshot_date BETWEEN a AND b` |

Mỗi query đo hai trường hợp:
- `rollup_wide`: scope `vn`, cả 221 node.
- `rollup_branch`: scope là một branch, tức một node.

## 2. Index đã có trước V11

| Bảng | Index | Cột |
|---|---|---|
| `vehicle_daily_snapshot` | PK | btree `(snapshot_date, vehicle_id)` |
| `vehicle_daily_snapshot` | `idx_vehicle_daily_snapshot_tenant_path_gist` | GiST `(owning_tenant_path)` |
| `vehicle_daily_snapshot` | `idx_vehicle_daily_snapshot_status` | btree `(snapshot_date, status)` |
| `fleet_daily_rollup` | PK | btree `(snapshot_date, scope_path)` |
| `fleet_daily_rollup` | `idx_fleet_daily_rollup_scope_gist` | GiST `(scope_path)` |

## 3. Hai index thêm ở V11 và lý do chọn

### 3.1. GiST `(snapshot_date, owning_tenant_path)` trên `vehicle_daily_snapshot`

Query rollup join mỗi node scope với snapshot theo **hai** điều kiện cùng lúc: ngày bằng D, và path nằm dưới scope. Trước V11 không có index nào phủ cả hai:
- PK `(snapshot_date, …)` chỉ thu hẹp được theo ngày. Với mỗi node, nó lấy toàn bộ khoảng 100.000 xe của ngày D rồi mới lọc `<@` từng dòng.
- GiST `(owning_tenant_path)` chỉ thu hẹp được theo path. Với mỗi node, nó lấy xe của node đó ở **mọi** ngày trong bảng rồi mới lọc ngày.

Btree không phục vụ được `<@` của ltree, nên index kết hợp phải là GiST. Muốn GiST chứa được cột `date` thì cần extension `btree_gist`.

### 3.2. Btree `(scope_path, snapshot_date)` trên `fleet_daily_rollup`

Đây là câu trả lời cho câu hỏi **"vì sao thứ tự cột trong composite index lại quan trọng"**. PK `(snapshot_date, scope_path)` và index mới gồm **cùng hai cột nhưng đảo thứ tự**:

- Query trend lọc `scope_path = X` (so bằng) và `snapshot_date BETWEEN` (khoảng).
- Với PK, cột đầu là cột khoảng. Postgres phải quét mọi dòng trong 90 ngày, tức 90 × 221 = 19.890 entry, để giữ lại 90 dòng của scope X.
- Với `(scope_path, snapshot_date)`, cột so bằng đứng trước. Postgres nhảy thẳng tới X, rồi đọc liền một đoạn 90 entry đã sắp theo ngày, nên không cần sort.
- Quy tắc rút ra: **cột so bằng đứng trước, cột khoảng đứng sau**. PK vẫn giữ thứ tự cũ vì nó phục vụ việc upsert theo grain và query "mọi scope của ngày D".

## 4. Phát hiện khi đo: CTE `params` chặn index

Lần đo đầu (bộ nhanh 20.000 xe × 10 ngày) cho thấy tạo index 1 xong mà `rollup_wide` **không đổi**, vì Postgres vẫn chọn GiST cũ. Plan chỉ ra lý do:

```
-> Nested Loop Left Join ... rows=59382
   Join Filter: (v.snapshot_date = p_1.d)
   Rows Removed by Join Filter: 534435
   -> Index Scan using idx_vehicle_daily_snapshot_tenant_path_gist ... rows=2687 loops=221
      Index Cond: (owning_tenant_path <@ s.scope_path)
```

- Bản đầu của query lấy ngày D từ một CTE `params`. CTE này được tham chiếu nhiều lần nên Postgres materialize nó, và giá trị `p.d` không được biết lúc lập plan.
- Vì vậy `snapshot_date = p.d` không vào được `Index Cond`, mà thành `Join Filter` chạy **sau khi** đã đọc dữ liệu. Postgres chỉ tìm theo path, đọc xe của mọi ngày rồi bỏ đi: 534k dòng bị loại ở `current_day`, 415k dòng ở `presence`.
- **Sửa:** viết thẳng `CAST(:snapshotDate AS date)` ở từng chỗ (vẫn là tham số bind, không nối chuỗi). Chạy lại trên cùng bộ dữ liệu:

| `rollup_wide`, 20k xe × 10 ngày | Thời gian | Buffers (shared hit) | Index dùng |
|---|---|---|---|
| Query cũ, trước V11 | 1.690 ms | 1.203.750 | GiST `(owning_tenant_path)` |
| Query cũ, sau V11 | 1.543 ms | 1.203.750 | GiST `(owning_tenant_path)`, index mới bị bỏ qua |
| Query mới, sau V11 | 897 ms | 97.507 | GiST `(snapshot_date, owning_tenant_path)` |

**Bài học:** index chỉ có tác dụng khi điều kiện lọc so cột với một giá trị Postgres biết được lúc lập plan. Tạo index xong phải EXPLAIN lại để chắc Postgres dùng nó.

## 5. Kết quả bộ đầy đủ (100k xe × 30 ngày)

Khoảng 2,97 triệu dòng snapshot, 221 node, chạy một tiến trình (xem mục 7). Plan đầy đủ nằm trong `bench/explain/out/`.

| Query | Trước V11 | Sau V11 | Index dùng sau V11 |
|---|---|---|---|
| `rollup_wide` (221 node) | 21.897 ms, 18.070.744 buffer (4,73 triệu đọc từ đĩa) | **2.765 ms**, 473.696 buffer | GiST `(snapshot_date, owning_tenant_path)` |
| `rollup_branch` (1 node) | 21,9 ms, 2.752 buffer | **4,5 ms**, 2.041 buffer | GiST `(snapshot_date, owning_tenant_path)` |
| `trend_90d` | 1,23 ms, 374 buffer | **0,14 ms**, 96 buffer | btree `(scope_path, snapshot_date)` |

Buffer = shared hit + read của node gốc.

- **`rollup_wide` nhanh hơn khoảng 8 lần và đọc ít hơn khoảng 38 lần.** Trước V11, mỗi lần tìm theo scope phải đọc xe của cả 30 ngày rồi bỏ 29 ngày (4,7 triệu block đọc từ đĩa). Sau V11, mỗi lần tìm chỉ lấy đúng xe của các ngày cần.
- **`trend_90d` nhanh hơn khoảng 9 lần.** Trước V11, Postgres dùng GiST `(scope_path)` rồi lọc 365 ngày xuống còn 90. Sau V11, nó nhảy thẳng tới scope rồi đọc liền 90 entry đã sắp theo ngày, không cần bước sort.

## 6. Nút thắt khi có 100k xe (đối chiếu với plan thật)

Phần lớn thời gian sau V11 không còn nằm ở việc đọc dữ liệu (khoảng 0,4 giây đọc qua index) mà ở bước **gom nhóm**:

| Node trong plan `rollup_wide` sau V11 | Số dòng | Thời gian | Ghi chú |
|---|---|---|---|
| Nested Loop → Bitmap scan của `presence` | 890.727 | khoảng 0,39 s | Mỗi xe × 3 tầng tổ tiên × 3 ngày. Dự đoán là khoảng 900k |
| Sort + GroupAggregate của `presence` | 890.727 → 300.000 → 221 | **khoảng 1,65 s** | `Sort Method: external merge Disk: 42448kB`, tràn ra đĩa |
| Sort + GroupAggregate của `current_day` | 296.910 → 221 | khoảng 0,28 s | Tràn ra đĩa 18,7 MB |
| JIT | | 0,28 s | Postgres biên dịch query vì chi phí ước tính cao |

- **Nút thắt là CTE `presence`.** Nó nhân mỗi xe lên theo số tổ tiên và số ngày (100k × 3 tầng × 3 ngày), rồi sort toàn bộ trên đĩa. Chi phí tăng tuyến tính theo số xe **nhân với độ sâu cây**. Cây 8 tầng (tối đa theo schema) sẽ cho khoảng 2,4 triệu dòng.
- Tăng `work_mem` cho job sẽ bỏ được bước ghi ra đĩa, nhưng không bỏ được việc nhân dòng.
- **Hướng sửa (cho job tuần 3, không làm trong tuần này):** gom theo path lá trước.
  - Các chỉ số đếm: `GROUP BY owning_tenant_path` chỉ còn khoảng 200 dòng, sau đó mới join với 221 scope để cộng dồn lên tổ tiên. Các số đếm cộng thẳng được vì mỗi xe chỉ nằm ở một path lá.
  - Added/removed **không** cộng thẳng từ lá lên được: xe chuyển giữa hai branch cùng org bị tính removed/added ở lá nhưng không đổi ở org. Cách đúng là join snapshot D với D-1 theo `vehicle_id`, lấy cặp `(path_D, path_D-1)` (NULL khi xe không có ở ngày đó), rồi `GROUP BY` cặp này. Số cặp khác nhau rất ít. Với mỗi scope `s`, xe tính là added khi `path_D <@ s` và `path_D-1` không `<@ s`.
- Query này chỉ chạy một lần mỗi ngày trong job, rồi ghi kết quả vào `rpt.fleet_daily_rollup`. API đọc bảng rollup đó (dạng `trend_90d`, chưa tới 1 ms), không chạy lại query này mỗi request.

## 7. Điều kiện đo

- Postgres 15 (container `postgres:15-alpine` của compose), cấu hình mặc định, `work_mem` 4 MB.
- `max_parallel_workers_per_gather = 0` và `max_parallel_maintenance_workers = 0`: container chỉ có `/dev/shm` 64 MB nên worker song song báo lỗi hết shared memory khi làm việc trên khoảng 3 triệu dòng. Chạy một tiến trình cũng giúp plan trước và sau so sánh được với nhau.
- Mỗi query đo một lần sau `VACUUM ANALYZE`. Cột "trước" có thêm phần đọc đĩa lúc cache còn lạnh, nên chênh lệch thời gian chỉ mang tính tham khảo. **Số buffer** là chỉ số ổn định hơn để so sánh.

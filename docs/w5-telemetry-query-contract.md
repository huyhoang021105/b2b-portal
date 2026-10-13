# Telemetry daily — query contract

Nền query/fixture cho `/telemetry/daily` và `/telemetry/vehicles`; chưa có HTTP endpoint, opaque cursor, metadata, cache hoặc export.
Daily là aggregate trực tiếp trên Fleet ngày đã chọn LEFT JOIN telemetry revision cao nhất, không đọc rollup tổ tiên cho SELF_ONLY; giữ nguyên schema/grain và writer hiện có.

- Ngày là ngày đo +07, kiểu LocalDate. Caller xác thực và resolve grants trước query; SELF_ONLY dùng `=`, subtree/GLOBAL dùng `<@` một node request.
- Fleet snapshot đúng ngày là tập xe/denominator, kể cả xe không có telemetry. Chọn revision cao nhất mỗi xe/ngày trước lọc tenant; cả Fleet và telemetry phải nằm trong scope. Latest nằm ngoài scope hoặc tenant NULL không cho đọc metric/revision/lineage, không fallback về revision cũ. Telemetry không có xe trong Fleet không được tính.
- MISSING gồm xe không có latest snapshot được phép đọc và snapshot ghi rõ MISSING. NULL ở một metric, PARTIAL, STALE hoặc trạng thái odometer NO_DATA/MISSING_START/MISSING_END không tự thành MISSING; list giữ nguyên enum của snapshot được đọc.
- `vehicles_reporting` đếm snapshot được phép đọc, kể cả status MISSING; `vehicles_silent` đếm xe không có snapshot được phép đọc. `vehicles_missing` theo định nghĩa MISSING ở trên, nên không đồng nhất silent. Reporting rate là tỷ lệ 0–1 làm tròn 4 chữ số, NULL khi total=0; avg SoH dùng metric không NULL, đơn vị %, cảnh báo SoH <80 và nhiệt độ >55°C.
- Không có Fleet trả số đếm 0/rate NULL, không khẳng định ngày đã build thành công. Có Fleet nhưng không có telemetry trả reporting rate 0 và avg SoH NULL.
- List sort vehicle_id ASC (BIGINT), keyset sau ID, page size 1–200 và một dòng lookahead. Filter status null đọc mọi xe; MISSING vẫn đọc xe không có snapshot. Revision/metric/lineage NULL khi không có snapshot; `telemetry_revision` là revision từng xe, không phải dataset build version.
- Mỗi SQL đọc cùng statement snapshot; daily và list chưa cam kết cùng snapshot xuyên request. Cursor HTTP phải bind ngày/filter/scope/policy và version. Metadata tương lai cần pin version Fleet và telemetry cùng transaction đọc, không dùng thời gian job khác để giả độ tươi.

Fixture chỉ chạy trong PostgreSQL test riêng: ba scope mode, root khác/tenant gần tên, revision chuyển tenant, metric NULL/NO_DATA/MISSING, telemetry ngoài Fleet và bản tin khác ngày. Chưa kiểm chứng cache/benchmark/UAT hoặc thay dashboard hiện có.

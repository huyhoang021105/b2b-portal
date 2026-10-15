# Hai dashboard J2: khoảng thời gian và so sánh tenant

Giữ nguyên UID hai dashboard, datasource và provisioning. Tên dashboard, panel,
chú giải và tiêu đề cột đã chuyển sang tiếng Việt. Không cần migration/backend mới.

- Bộ chọn thời gian góc phải là bộ lọc chung; bỏ biến `day` riêng của J2.
  Request dùng khoảng nửa mở `[From, To)`. Khoảng gom căn theo +07, tự chọn từ
  1 giờ trở lên, tối đa khoảng 96 điểm: 24 giờ → 1 giờ, 7 ngày → 2 giờ,
  30 ngày → 8 giờ. Zoom để xem theo giờ; percentile tính từ request gốc,
  tỷ lệ lấy tổng lỗi / tổng yêu cầu từng khoảng. Bucket đầu đặt điểm tại From.
  Đường có marker và không tô cột. Bucket thiếu mẫu trả NULL để ngắt đường;
  không nối thẳng giữa hai ngày xa nhau khi ở giữa không có dữ liệu.
  Hai biểu đồ độ trễ/số lỗi xếp trên–dưới, mỗi biểu đồ toàn chiều ngang;
  hai biểu đồ Telemetry theo ngày vẫn giữ cạnh nhau vì ít điểm hơn.
- Action List lọc `last_seen_at` trong khoảng, hiển thị **trạng thái hiện tại**.
  Đây không phải báo cáo lịch sử trạng thái. `occurrence_count` vẫn là lũy kế.
- Biểu đồ trạng thái trả một cột số cho mỗi trạng thái, có màu cố định; chú giải
  tên trạng thái, số đếm xem tooltip. Không làm tròn 99,9% thành nhãn 100%.
  Bảng top vẫn xếp theo số lần xuất hiện, đưa ưu tiên/trạng thái ra đầu và tô màu P1/P2/P3.
- Telemetry là snapshot cả ngày Việt Nam giao với khoảng chọn. Tổng quan và bảng
  lấy ngày mới nhất của tenant đang chọn trong khoảng; xu hướng lấy từng ngày.
  Ngày dữ liệu có trong bảng. Điểm ngày đầu giao một phần khoảng chọn đặt tại From.
  Ngày thiếu snapshot trả NULL để ngắt đường.
  Cha/đối chiếu dùng đúng cùng ngày; không lấy ngày cũ thay thế khi thiếu dữ liệu.
- `Phạm vi đơn vị` bao gồm tenant con; `Đơn vị đối chiếu` chọn độc lập. Bảng so sánh
  có một dòng mỗi chỉ số, các cột giá trị đang chọn, cha trực tiếp, đối chiếu và
  hai kết quả so sánh. Với số lượng, cột `So với cha` chia đang chọn cho **cha trực tiếp**,
  cùng thời gian/ngày dữ liệu.
  Ví dụ 20 yêu cầu lỗi trên 100 lỗi của cha = 20%; tỷ lệ lỗi vẫn là lỗi / yêu cầu
  của từng tenant. `So với đối chiếu` của dòng số lượng chia cho đơn vị đối chiếu, cho phép
  xem tỷ số trực tiếp (ví dụ 30/10 = 300%). Tỷ số có thể vượt 100%.
- Cột `Cách so sánh` ghi đơn vị từng dòng: số lượng dùng tỷ trọng (%), tỷ lệ lỗi,
  tỷ lệ gửi dữ liệu và SoH dùng đang chọn − mốc (điểm phần trăm); p95 dùng
  (đang chọn − mốc) / mốc × 100 (%), âm là nhanh hơn, dương là chậm hơn.
  Ví dụ tỷ lệ lỗi 2,98% so với 5,82% = −2,84 điểm %, không phải thiếu dữ liệu.
- Không cộng các rollup cha/con, không lấy trung bình các percentile/tỷ lệ hoặc
  coi SoH là đại lượng cộng dồn. Phép chia mẫu số 0 hoặc dữ liệu thiếu giữ NULL;
  chênh lệch so với tỷ lệ 0% vẫn tính được. Hai cột kết quả bỏ hậu tố (%) vì đơn vị theo từng dòng.
  Tenant gốc không có cha: giá trị cha và tỷ trọng để trống.
- Thêm đường so sánh tỷ lệ lỗi theo giờ và tỷ lệ xe gửi dữ liệu theo ngày.
  SoH (%) và số xe cảnh báo dùng hai trục có đơn vị riêng. Cảnh báo pin là lượt
  điều kiện (SoH <80% + nhiệt >55°C); một xe có thể đóng góp hai lượt.

Kiểm chứng: `./gradlew test --tests '*DashboardScopeIntegrationTest' --no-daemon`.
Test SQL qua PostgreSQL thật với reader chỉ có SELECT: range một/hai ngày, biên To,
giờ +07, scope cha/con/sibling, thiếu mẫu, cha gốc, cùng ngày và tỷ trọng không trùng.
Local WARP dùng prefix `TESTCONTAINERS_RYUK_DISABLED=true TESTCONTAINERS_HOST_OVERRIDE=127.0.0.2`.
Ngày 14/10/2026: 8 test pass (2 dashboard + 6 ArchUnit), không skip; 17 panel J2
query thành công qua Grafana 13.0.2. Trình duyệt xác nhận Apply absolute range
đổi số vụ việc 12→4 và SoH 88→90 trên fixture riêng; ảnh/JSON ở `build/j2-dashboard-preview/`.

Nghiệm thu UAT sau khi DevOps cập nhật provisioning: dùng khoảng lịch sử
24/08–22/09/2026 nếu chỉ có dữ liệu demo; khoảng hiện tại có thể rỗng. Chọn
`vn.xanh_ha_noi`, đối chiếu `vn.gsm_sai_gon`; kiểm tra Query inspector, đổi range
và scope rồi đối soát từng chỉ số với SQL. Biến scope là bộ lọc trên datasource
PostgreSQL dùng chung; quyền truy cập dashboard/datasource do Grafana quản lý.

## Bộ demo local gần hiện tại

`python3 bench/refresh_local_dashboard_demo.py --today 2026-10-14` bổ sung cửa sổ
07–13/10, có backup và hash bảo vệ dữ liệu cũ. Request dùng generator v2 có biến
thiên ngày/giờ/tenant, không xóa v1. Cases có marker `j2-dashboard-v3`, 6 trạng thái
và P1/P2/P3; đây là fixture trạng thái ban đầu SYNTHETIC, không phải bằng chứng
lifecycle thật. Telemetry được ingest qua API, giữ Fleet làm denominator và chạy
job bằng image local hiện có, Flyway/scheduler tắt, chỉ build ngày mới chưa có.
Ngày biên đã có report giữ nguyên; không reset DB hoặc đổi image app đang chạy.

Run 14/10: thêm 11.951 request, 336 cases và ACK 1.017 event Telemetry; các report
08–13/10 có lineage thật. 8 test Java pass; 68 truy vấn panel (24 giờ/7 ngày/30 ngày
và scope con so với cha/đối chiếu) pass; 9 đối soát Telemetry/Fleet/lineage đều 0 mismatch. Ảnh/JSON,
log và backup ở `build/local-dashboard-demo-2026-10-14/`. Mặc định dashboard mới
là Last 7 days; URL đã có `from/to` sẽ giữ khoảng riêng của URL đó.
Rerun cùng seed: request/case/event/snapshot giữ nguyên 11.951/336/1.017/1.017;
revision snapshot vẫn 1, không build lại ngày đã có hoặc sửa lịch sử.

Trước bàn giao MR, đồng bộ `develop` tại `50ed673` đã có Fleet của J1 và chạy lại
`DashboardScopeIntegrationTest` cùng `FleetOverviewDashboardIntegrationTest`:
16 test Java pass (2 J2, 8 Fleet, 6 ArchUnit), không lỗi hoặc skip; 8 test Python
client-generator pass. Script demo kiểm tra cú pháp và `--help`; không nạp lại dữ liệu
trong lần chuẩn bị MR. Loader 30 ngày và deploy UAT nằm ngoài phần đã hoàn thành.

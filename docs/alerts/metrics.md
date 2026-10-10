# Đo chất lượng alert J1 trên `incidents.yaml`

Nguồn: `IncidentReplayTest` chạy đúng code production (`AlertConditions` + `RuleEvaluator`, policy trong
`AlertRule`) trên `src/test/resources/alerts/incidents.yaml` (13 chuỗi × 14 ngày, dữ liệu tổng hợp).
Kết quả máy sinh ra ở `build/alert-metrics.json`. Chạy lại: `./gradlew test --tests "*IncidentReplayTest"`.

## Kết quả (08/10/2026)

| Chỉ số | Giá trị |
|---|---|
| Alert đã bắn | 7 (6 đúng, 1 sai) |
| Sự cố có trong dữ liệu | 7 (phát hiện 6) |
| **Precision** | **0,857** |
| **Recall** | **0,857** |
| MTTD trung bình / lớn nhất | 0,5 ngày / 1 ngày |

Cách đếm: sự cố là một chuỗi ngày liên tiếp có nhãn 1. Alert bắn vào một ngày nằm trong sự cố thì là đúng,
bắn ngoài sự cố thì là sai. Sự cố không có alert nào bắn bên trong thì là bỏ sót. MTTD tính từ ngày đầu sự cố
tới ngày alert bắn, theo đơn vị ngày vì dữ liệu là snapshot ngày.

## Policy và ngưỡng

| Rule | Điều kiện | min_sample | consecutive / recovery / cooldown |
|---|---|---|---|
| D1 `unassigned_over_7d` tăng vọt | hôm nay − median 7 ngày trước ≥ max(3, ⌈5% tổng xe⌉); cần ít nhất 3 ngày lịch sử | 20 xe | 2 / 2 / 2 ngày |
| D2 `removed_1d` bất thường | removed_1d ≥ max(3, ⌈3% tổng xe D−1⌉) | 20 xe | 1 / 1 / 1 ngày |
| D3 lệch J1–J2 | total_vehicles ≠ vehicles_total, hoặc thiếu dòng telemetry khi job đã SUCCESS | — | 1 / 1 / 0 |

Ngưỡng được chọn sao cho dữ liệu golden 30 ngày (dữ liệu vận hành bình thường) **không bắn alert nào**.
Biên an toàn đo trên golden:
- D1 ở Xanh Hà Nội: lần tăng lớn nhất là +4 trong khi ngưỡng là 5.
- D1 ở chi nhánh: tăng lớn nhất +2, ngưỡng 3.
- D2: lần xoá lớn nhất là 2 xe, ngưỡng tối thiểu 3.

Biên này hẹp. Nếu golden đổi thì cần đo lại.

## Từng bẫy

| Chuỗi | Bẫy | Kết quả |
|---|---|---|
| `d1_one_day_noise` | Tăng vọt 1 ngày | Không bắn (consecutive = 2) |
| `d1_small_scope` | Scope 12 xe | Không bắn (min_sample 20) |
| `d1_missing_baseline` | 4 ngày đầu NULL | Không bắn: NULL không bị coi là 0, cần ≥3 ngày lịch sử |
| `d2_null_first_day` | `removed_1d` NULL | Không bắn |
| `d2_small_branch` | Chi nhánh 15 xe | Không bắn |
| `d3_telemetry_not_built` | Job telemetry chưa chạy | Không bắn; việc này thuộc rule freshness F1–F3 |
| `d1_relapse` | Hồi phục rồi tái phát | Bắn 2 alert riêng (ngày 4 và 8), không trùng |

## Giới hạn đã biết (không giấu)

1. **Bỏ sót sự cố trôi dần** (`d1_gradual_drift`): xe chưa gán tăng mỗi ngày một ít, median 7 ngày trôi theo nên
   chênh lệch không bao giờ đạt ngưỡng. Muốn bắt được loại này cần thêm một rule ngưỡng tuyệt đối
   (ví dụ `unassigned_over_7d` > 5% tổng xe). Chưa làm vì golden đã có lúc đạt 5,5% (Xanh Hà Nội, ngày 16).
2. **Báo nhầm khi thanh lý xe theo kế hoạch** (`d2_borderline_retirement`): xoá đúng 3 xe trên 90 thì chạm
   ngưỡng tối thiểu. Rule không phân biệt được xoá có kế hoạch với xoá nhầm, vì nguồn không có lý do xoá.
   Runbook D2 hướng dẫn kiểm tra kế hoạch thanh lý trước khi xử lý.
3. **Baseline bị nhiễm khi sự cố dài**: median 7 ngày sẽ "học" sự cố nếu nó chiếm từ 4 ngày trở lên trong
   cửa sổ, và một sự cố tái phát sau đó có thể không bắn được nữa. Theo tính tay trên `d1_relapse`: nếu cooldown
   là 3 ngày thì lần tái phát sẽ rơi vào lúc baseline đã nhiễm và bị bỏ sót, nên chọn cooldown 2 ngày.
   Điểm này chưa có test riêng.
4. **Thiên lệch người viết**: nhãn và ngưỡng do cùng một người đặt. Số trên đây là cận trên. Khi mentor phát
   `incidents.yaml` chính thức thì chạy lại trên file đó và báo số đó.
5. Rule freshness F1–F3 không nằm trong file này vì không phải chuỗi giá trị theo ngày. Chúng được kiểm tra bằng
   test của `FreshnessService` (bắn / không bắn theo `job_run_log` dựng sẵn).
6. **Ngày đã được phán xét không được đánh giá lại khi build lại.** Mỗi (rule, scope) nhớ thời điểm quan sát cuối đã
   phán xét; một ngày được replay/backfill sau đó (revision 2) có cùng thời điểm nên bị bỏ qua. Ngày **chưa** được
   phán xét (ví dụ D3 khi telemetry chưa build, hoặc mẫu quá nhỏ) vẫn được đánh giá ở lần chạy sau, nếu chưa có
   ngày mới hơn của cùng scope được phán xét. Làm đúng hơn cần nhớ `revision` đã phán xét của từng ngày; chưa làm.

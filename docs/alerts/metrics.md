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
6. **Correction ngày đã phán xét (V25).** Mỗi quan sát được lưu trong `ops.alert_observation`. Quan sát của một ngày
   đã phán xét mà khác signal (build lại, backfill, dữ liệu đến muộn) làm store replay toàn bộ lịch sử của
   (rule, scope) bằng chính `RuleEvaluator.step`, rồi alert đang mở đi theo kết quả: mở mới (`FIRE`), giữ (`STILL_OPEN`)
   hoặc đóng với ghi chú `resolved by correction` (`RESOLVE`). Dòng alert đã đóng không bị xoá hay sửa: lịch sử và số
   đo MTTD ở trên giữ nguyên. Cùng ngày, cùng signal → `ALREADY_SEEN`. Test: `AlertCorrectionIntegrationTest`,
   `RuleReplayTest`. Còn giới hạn:
   - (rule, scope) đã có state trước V25 không có lịch sử lưu, được đánh dấu `replayable = false`: correction trên
     chúng bị bỏ qua như trước, để không đóng nhầm alert đang mở.
   - Replay chỉ sửa episode hiện tại. Correction làm một episode vừa đóng phải mở lại thì mở lại chính dòng đó (không
     tạo dòng trùng). Episode trong quá khứ mà dữ liệu sửa cho thấy lẽ ra phải có thì không được thêm; episode cũ mà
     dữ liệu sửa cho thấy không có thật thì dòng `RESOLVED` vẫn giữ và vẫn tính trong lịch sử.
   - `FIRE`/`RESOLVE` do correction có thể nói về một ngày đã qua; nơi gửi thông báo cần ghi rõ là correction.
   - Cùng thời điểm, cùng signal nhưng detail khác → `ALREADY_SEEN`, detail cũ được giữ.
   - Số P/R/MTTD ở trên đo trên fixture không có correction, nên không đổi; chưa có fixture correction được gắn nhãn.
   - Quan sát của rule freshness (mỗi lần kiểm tra) cũng được lưu; chưa có retention.

# J2 alert replay tuần 5

Chạy `J2Week5AlertAndRequestIntegrationTest.labelledReplayMeasuresAllRulesUsingProductionStoreAndEvaluator` với PostgreSQL 15 thật. Fixture CSV có 6 incident và 7 tình huống không phải incident; mỗi fixture đi qua conditions/evaluator/store production, không qua evaluator thay thế. Kết quả máy ở `bench/result-alert-w5-j2.json`; test ghi số gốc vào `build/j2-alert-quality.json`.

| Rule | TP | FP | FN | Precision | Recall | MTTD theo thời gian fixture |
|---|---:|---:|---:|---:|---:|---|
| R1_REQUEST_ERROR_RATE | 2 | 0 | 0 | 100% | 100% | 2 giờ |
| R2_REQUEST_P95 | 2 | 1 | 0 | 66,7% | 100% | 2 giờ |
| C1_P1_CASE_OVERDUE | 1 | 0 | 0 | 100% | 100% | 1 giờ |
| T1_TELEMETRY_MISSING | 1 | 0 | 0 | 100% | 100% | 2 ngày |
| Tổng | 6 | 1 | 0 | 85,7% | 100% | 9,5 giờ |

MTTD = thời điểm FIRE − bắt đầu incident trong fixture, không phải thời gian xử lý Java. T1 cần hai ngày đủ dữ liệu nên kéo trung bình tổng lên cao. Fixture bình thường và thiếu mẫu không fire, trừ batch 02:00 bình thường nhưng p95 650 ms: R2 fire sau hai quan sát và được tính đúng là FP. Chưa có exclusion/baseline riêng theo lịch batch; đây là phần chưa đạt Strong, không che FP bằng cách đổi nhãn.

Recall trên fixture vượt ngưỡng Expected 60%; không suy rộng thành recall của dữ liệu thật UAT. Threshold cố định 5%/500 ms/20%, scope hierarchy và sample gate cần xem lại khi có traffic thật. LOW_SAMPLE/ABSENT giữ trạng thái, không tự đóng alert. Correction/delete bucket thay quan sát cũ, ngoài lookback cần replay; dữ liệu chưa build do freshness J1 theo dõi. Runbook và cách chạy: `docs/w5-j2-alerts-and-request-version.md`.

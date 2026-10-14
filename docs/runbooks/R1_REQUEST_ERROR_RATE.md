# R1_REQUEST_ERROR_RATE

Ngưỡng: error_count / total_requests >= 5%, ít nhất 100 request/hour, hai giờ liên tiếp.

So sánh SQL raw theo scope/component/route, kiểm tra 4xx, 5xx, timeout và upstream.

Đọc `ops.alert` theo rule_id và scope_key, không chia sẻ payload nhạy cảm. R1/R2 dedup theo scope/component/route; T1 theo scope; C1 theo `case:<id>` và tick làm tròn giờ. R1/R2 phục hồi sau hai giờ OK, cooldown một giờ; T1 sau một ngày OK, cooldown một ngày; C1 sau một tick OK. LOW_SAMPLE/ABSENT không phán đoán và không đóng alert.

Nếu dữ liệu được correction/backfill, replay khoảng ngày sửa qua runner J2; lịch sử V25 thay quan sát cùng mốc, không cộng thêm một ngày. Scheduler tự đọc lại cửa sổ lookback. Sau xử lý kiểm tra alert RESOLVED và metadata SQL đúng dataset version. Không reset database hay tự chạy backfill UAT.

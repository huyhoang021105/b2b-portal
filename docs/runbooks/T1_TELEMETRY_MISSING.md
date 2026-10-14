# T1_TELEMETRY_MISSING

Ngưỡng: MISSING >= 20% fleet, ít nhất 20 xe, hai ngày đã build liên tiếp.

Kiểm tra ingest, latest revision, scope xe và job telemetry; PARTIAL/NO_DATA không tự coi là MISSING.

Đọc `ops.alert` theo rule_id và scope_key, không chia sẻ payload nhạy cảm. R1/R2 dedup theo scope/component/route; T1 theo scope; C1 theo `case:<id>` và tick làm tròn giờ. R1/R2 phục hồi sau hai giờ OK, cooldown một giờ; T1 sau một ngày OK, cooldown một ngày; C1 sau một tick OK. LOW_SAMPLE/ABSENT không phán đoán và không đóng alert.

Nếu dữ liệu được correction/backfill, replay khoảng ngày sửa qua runner J2; lịch sử V25 thay quan sát cùng mốc, không cộng thêm một ngày. Scheduler tự đọc lại cửa sổ lookback. Sau xử lý kiểm tra alert RESOLVED và metadata SQL đúng dataset version. Không reset database hay tự chạy backfill UAT.

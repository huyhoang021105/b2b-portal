# B1 và kill batch — kết quả 08/10/2026

`result-w4.json` được rút từ run thật trên develop `8b7b61c`, một client/một ingest replica, PostgreSQL 15, Java 17, phát 60 giây, drain tối đa 120 giây. Snapshot này bao gồm MR 75/V21 và readiness từ MR 77. Chi tiết máy, image/jar và container/run ID nằm trong JSON.

| Mode | Event | Throughput (event/s) | p95 giao event (ms) | Recovery (s) | Lost/duplicate/unexpected/pending |
|---|---:|---:|---:|---:|---|
| Steady | 9.531 | 158,84 | 11,0 | không kill | 0/0/0/0 |
| Outage | 6.738 | 111,83 | 13,2 | 9,864 | 0/0/0/0 |

p95 tính từ lần gửi đầu đến ACK, gồm retry; không phải latency của riêng từng attempt. Không đủ cơ sở kết luận nhanh hơn Tuần 2 vì khác cấu hình/máy/số client.

## Tái lập trên stack riêng

```bash
TESTCONTAINERS_RYUK_DISABLED=true TESTCONTAINERS_HOST_OVERRIDE=127.0.0.2 ./gradlew test \
  --tests '*B1OutageIntegrationTest' --tests '*BatchKillRecoveryIntegrationTest'
```

Runner cần Docker và các image PostgreSQL 15, Java 17, Python 3.12; không cần Python trên host. Host override phải trỏ tới Docker daemon mà runner truy cập được; bỏ hoặc thay `127.0.0.2` theo môi trường. Không chạy kill trên compose demo.

Mặc định artifact nằm ở `build/w4-artifacts/`; có thể đổi bằng `J2_ARTIFACT_DIR`. Giữ cả thư mục làm CI artifact: result tổng, từng mode, manifest, đối soát DB, log app/client, `batch-kill-recovery.json` và `batch-kill-app.log`. CI trung tâm cần thêm đường dẫn này vào cấu hình lưu artifact; Gradle không tự upload file.

Batch test tạo 10 xe, giữ marker ở lần INSERT thứ 4 trong transaction rồi kill container app thật. Assert dữ liệu cũ còn nguyên, step dimension đã commit không chạy lại, run bỏ dở được ghi FAILED/recovery; chờ lease hết rồi resume cùng command. Kết quả sáu bảng báo cáo khớp lần chạy sạch; lineage D−1 không đổi. Lease 20 giây chỉ dành cho fixture nhỏ này, không thay config 10 phút của ứng dụng.

Full suite trên develop `8b7b61c`: 179 test Java pass, không skip, gồm hai mode B1, kill batch và kiểm tra fail-fast của client; 8 test Python pass; report và manifest/log đầy đủ được giữ ngoài Git để tránh phình MR. Số đo lấy từ bản tích hợp V21; không dùng làm cam kết throughput cho môi trường khác.

Full suite gồm replay/correction/backfill, tenant repair V21, SLA, đối soát J1–J2 và ArchUnit. Mạng bridge mặc định bị reset kết nối PostgreSQL ở máy có WARP; chạy với `W4_TEST_NETWORK` trỏ tới network test riêng `169.254.113.0/24`, không ngắt WARP. Giữ test report với cấu hình mạng thực của run.

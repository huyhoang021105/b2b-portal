# B1 CI warmup — sửa lỗi sau MR 74

MR 74 đã merge; pipeline develop `1591081`, job `8970046`, chạy commit `bac789b` thất bại ở `B1OutageIntegrationTest.java:61`: chờ hơn 10 event trong DB tối đa 15 giây, trước khi kill ingest. JUnit chỉ ghi `test marker timed out`; không có stdout client để xác định vì sao client của runner chưa ghi được dữ liệu.

Pipeline MR `1590905` xanh chỉ chạy scan/upload source, không chạy Gradle test. Cần phân biệt trạng thái scan xanh với test đã pass; yêu cầu DevOps bật job test cho MR/nhánh fix và giữ JUnit cùng `build/w4-artifacts/`.

## Thay đổi

- Probe HTTP từ chính Python client tới ingest, POST một event và đối chiếu commit trong PostgreSQL trước khi benchmark. Probe không mang `bench_run`, nên không vào manifest/reconciliation B1.
- Chờ warmup tối đa 60 giây; kiểm tra tiến trình benchmark chưa kết thúc trước khi kill. Nếu client thoát sớm, báo exit code và log ngay. Không bỏ assert retry, pending hoặc đối soát mất/trùng.
- Client test dùng NO_PROXY để truy cập trực tiếp network riêng; log benchmark được ghi trong container từ lúc khởi động và giữ cả khi test fail.
- Mặc định lưu artifact dưới `build/w4-artifacts/`. Thêm `W4_B1_CLIENT_START_DELAY_SECONDS` để tái lập client khởi động chậm; mặc định 0.

## Tái lập regression

```bash
W4_B1_CLIENT_START_DELAY_SECONDS=20 TESTCONTAINERS_RYUK_DISABLED=true \
TESTCONTAINERS_HOST_OVERRIDE=127.0.0.2 ./gradlew test --tests '*B1OutageIntegrationTest'
```

Host override cần trỏ tới Docker daemon mà runner truy cập được; thay/bỏ giá trị local theo môi trường. Test tạo container/DB/network riêng, không chạy kill trên stack demo.

Đã chạy cùng delay 20 giây: code cũ tái hiện đúng timeout dòng 61; bản sửa pass kill/restart và đối soát 28.515 event, lost/duplicate/unexpected/pending = 0. Report/log/manifest được giữ ngoài Git. Đây là bằng chứng cho regression khởi động chậm; nguyên nhân chi tiết của client trong job cũ chưa có log để kết luận.

Bản cuối đã chạy toàn bộ `./gradlew test`: **174 test Java pass, không skip**, cùng **8 test Python pass**. Full suite dùng network PostgreSQL riêng qua `W4_TEST_NETWORK`, giữ WARP hoạt động. Chưa có kết quả Gradle test của bản sửa trên runner DevOps.

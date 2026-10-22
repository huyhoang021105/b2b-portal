# Nguồn tham chiếu, giới hạn bằng chứng và thuật ngữ

Phiên bản: 1.0 · Ngày: 22/10/2026 · Trạng thái: Dự thảo đầy đủ để thẩm định nghiệp vụ

## 1. Nguồn và cách sử dụng

SRC-01 /home/tts/Downloads/BRD_Tham_Khao_Fleetio_Tieng_Viet.pdf: đọc nội dung PDF 20 nhóm nghiệp vụ, stakeholders, luồng và field gợi ý. Tài liệu tự ghi đây là phân tích tham khảo, không phải BRD nội bộ Fleetio. Bộ BRD này dùng nó làm nguồn ý tưởng, không xác minh tình trạng tính năng Fleetio trên web hoặc sao chép giả định thành hiện trạng dự án.

SRC-02 /home/tts/Downloads/datauat/: ba JSON vehicle, driver và asset_assignment. Thống kê số lượng, field, kiểu JSON, tỷ lệ NULL và kiểm tra reference ở 05/Excel. Không chép giá trị PII/ciphertext.

SRC-03 /home/tts/Downloads/telemetry_sample (2)/: README, generate_telemetry.py, device map, latest battery, ODO, trip, raw, ground_truth. Quy tắc sample và case cài sẵn được giữ nguồn; ground truth không tự trở thành expected cho contract API khác định nghĩa.

SRC-04 README.md, build.gradle.kts, src/main/resources/application.yml, src/main/resources/db/migration/V1..V27: stack, cấu hình, schema nguồn/report/ops, ledger và MV. Sự tồn tại bảng không chứng minh luồng tác nghiệp đã hoạt động.

SRC-05 docs/decisions/004..010, docs/data-dictionary-j1.md, docs/data-dictionary-j2.md, docs/snapshot-vs-rollup-j1.md: metric, snapshot, rollup, event contract, tenant, replay. Phụ lục schema giữ nguyên version nguồn; có phần cũ hơn W5.

SRC-06 docs/w5-telemetry-query-contract.md, docs/w5-action-list-query-contract.md, docs/w5-request-report-query-contract.md, docs/w5-dataset-version-contract.md, docs/w5-j2-telemetry-projection-export.md: nguồn ưu tiên khi mô tả route mới, scope, cursor, ledger/cache/projection/export; đối chiếu controller và domain source. Nếu docs lịch sử khác route mới, ghi xung đột thay vì hợp nhất ngầm.

SRC-07 src/main/java/com/company/report/: adapter/in, usecase, domain, adapter/out của fleet/identityreport/telemetry/errorcase/requestreport/alerting/ingest/shared. Kiểm tra trạng thái error case, quyền, response/metadata và giới hạn thực thi theo mã hiện có.

SRC-08 src/test/, client-generator/, bench/, grafana/: fixtures, edge cases, golden/replay, dashboard và kết quả benchmark đã lưu. Sự tồn tại test/kết quả lịch sử không thay việc chạy nghiệm thu phiên bản hiện tại. Không thực thi ứng dụng, không can thiệp database/UAT trong đợt biên soạn này.

SRC-09 frontend.md: phần đầu đánh dấu kế hoạch frontend riêng đã dừng; chỉ dùng làm lịch sử/ý tưởng, không dùng làm cam kết đã có UI.

project_evidence_index.csv lưu đường dẫn/hash các file project thuộc nhóm tài liệu/mã/cấu hình liên quan; source_manifest.json lưu file dữ liệu và checksum. Index là kiểm kê bằng chứng, không phải tuyên bố review từng dòng source. Tài liệu Word/Excel được sinh từ nội dung chuẩn Markdown và dữ liệu aggregate bằng tools/build_documents.py, dùng thư viện chuẩn Python.

## 2. Mức độ tin cậy và giới hạn

Ưu tiên mã và contract route hiện tại cho hành vi API; migration cho DDL theo phiên bản; file dữ liệu cho điều quan sát được; PDF cho ý tưởng mở rộng. Quyết định business cuối cùng thuộc stakeholder. Phân loại HT không đồng nghĩa production-ready; DL không đồng nghĩa dữ liệu đầy đủ lịch sử; ĐX cần thiết kế triển khai. Những trường chưa suy được do toàn NULL được đánh dấu; không tự gán kiểu hoặc NOT NULL từ tỷ lệ sample.

## 3. Thuật ngữ

| Thuật ngữ | Định nghĩa |
| --- | --- |
| Organization | Tổ chức pháp nhân/chủ thể kinh doanh |
| Tenant node / scope | Node tổ chức dùng phân vùng dữ liệu/quyền, có cây path |
| Owner / holder / manager | Chủ sở hữu / người giữ / đơn vị quản lý; không đồng nhất |
| Driver / user_account | Người vận hành xe / tài khoản đăng nhập; liên kết tùy chọn |
| Snapshot | Ảnh dữ liệu tại grain và ngày xác định |
| Rollup | Số tổng hợp từ snapshot/sự kiện theo grain scope/ngày/giờ |
| Grain | Tập khóa xác định ý nghĩa đúng một dòng |
| SOC / SOH | Mức pin khả dụng / sức khỏe pin; phần trăm khác nhau |
| ODO | Số công-tơ-mét tích lũy; delta khác quãng đường chuyến nếu thiếu dữ liệu |
| IMEI / serial pin | Định danh thiết bị thông tin / định danh vật lý pin |
| Occurred / received | Thời điểm xảy ra nghiệp vụ / hệ thống nhận được |
| Revision xe | Phiên bản metric từng xe/ngày |
| Dataset revision | Counter ghi dữ liệu thành công trong ledger |
| Lifecycle token | Dấu phiên bản trạng thái các lần chạy job, gồm cả thất bại |
| MV projection | Materialized view tối ưu đọc khi vector nguồn khớp |
| data_as_of | Watermark dataset theo committed_at, khác giờ tạo response |
| Idempotency | Lặp cùng lệnh không tạo tác động nghiệp vụ thêm |
| Lineage | Liên hệ từ dòng báo cáo đến run/sự kiện/nguồn |
| Issue / error case | Sự cố xe / ca lỗi phần mềm hoặc vận hành hệ thống |
| WO / service entry | Phiếu sửa chữa / bản ghi dịch vụ đã hoàn tất |
| kW / kWh | Công suất / năng lượng; không thay thế nhau |
| TCO | Tổng chi phí sở hữu theo chính sách tài chính được duyệt |
| UAT / RTM | Nghiệm thu người dùng / ma trận truy vết yêu cầu–kiểm thử |

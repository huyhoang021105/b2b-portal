# Đặc tả màn hình và biểu mẫu nghiệp vụ

Phiên bản: 1.0 · Ngày: 22/10/2026 · Trạng thái: Dự thảo đầy đủ để thẩm định nghiệp vụ

## 1. Nguyên tắc trải nghiệm

Các màn hình sau là ĐX cho portal, có thể sử dụng API hiện có ở phần đọc. Grafana hiện có là công cụ demo/report, không coi toàn bộ màn hình đã được triển khai. Người dùng luôn thấy tổ chức đang chọn, ngày nghiệp vụ và độ mới dữ liệu. Bộ lọc scope không cấp quyền. Nhãn % phải xác định thang dữ liệu; 0 hiển thị 0, null hiển thị “Chưa có dữ liệu”. Không render KPI thành 0 chỉ vì tải lỗi. Chuyển filter nhanh phải hủy hoặc bỏ response cũ.

Danh sách có loading/empty/error/retry; lỗi kèm trace ID có thể sao chép. Cursor hết hiệu lực thì thông báo “Dữ liệu đã cập nhật, vui lòng tải lại danh sách” và giữ filter. Thao tác ghi dùng idempotency và khóa version; người dùng thấy conflict và có lựa chọn tải lại, không tự ghi đè. Dữ liệu nhạy cảm chỉ hiển thị theo quyền field và mục đích.

## 2. Danh mục màn hình

| Mã / màn hình | Bộ lọc / đầu vào | Cột / khối hiển thị | Thao tác / kiểm tra |
| --- | --- | --- | --- |
| SCR-01 Tổng quan | Ngày, scope, loại xe nếu backend hỗ trợ | Tổng xe, trạng thái, assigned, unassigned>7, active_rate, reporting, missing, SOH, watermark | Drill-down theo cùng filter; không cộng cha/con; rate theo route |
| SCR-02 Danh sách xe | Ngày/scope/status/model/từ khóa theo API hỗ trợ | ID dạng text, VIN, biển số, model, tenant, driver, status, lock, sync, chất lượng | Xem chi tiết; CRUD/import G1 cần API mới |
| SCR-03 Chi tiết xe | vehicle_id, khoảng thời gian | Hồ sơ, owner/holder/manager, pin, phân công, chuyến, ODO, kiểm tra, WO, chi phí, lịch sử | Tab lịch sử không tự suy từ latest; PII theo quyền |
| SCR-04 Tài xế | scope/status/hiệu lực | driver_id, tên che theo quyền, phone_last4, tài khoản liên kết, xe giao | Tạo/sửa G1; báo trùng và ngoài hiệu lực |
| SCR-05 Giao nhận | xe, tài xế, thời gian, master, ODO/SOC, ảnh | Lịch xe, xung đột, biên bản nhận/trả | Xác nhận atomic; chặn chồng khoảng; thiếu ODO cần lý do |
| SCR-06 Telemetry | ngày/scope/data_status | Reporting theo định nghĩa, silent, missing, SOH, nhiệt, source revisions | List latest revision hợp quyền; báo rebuilding và freshness |
| SCR-07 Pin/thiết bị | serial/IMEI/xe/ngày | SOC, SOH, cycles, V/A, nhiệt, bảo vệ, recorded_at, lịch gắn | Mới nhất và lịch sử tách riêng; mapping G1 có hiệu lực |
| SCR-08 Hành trình/ODO | xe/ngày/khoảng, quality | Trip start/end, km, duration, map, start/end ODO, delta, status | Chuyến chưa hoàn tất có nhãn; tọa độ bị che khi không quyền |
| SCR-09 Kiểm tra | xe được giao, mẫu, ODO/SOC, answers, ảnh | Mục bắt buộc/an toàn, kết quả, người nộp, version mẫu | Lưu nháp, nộp, ký; fail sinh issue một lần |
| SCR-10 Sự cố xe | priority/status/assignee/xe | Nguồn, mô tả, ảnh, safety impact, WO liên kết, hạn xử lý | Tạo, triage, giao việc, giải quyết/đóng có lý do |
| SCR-11 Bảo trì/WO | scope/status/hạn/người xử lý | Hạng mục, hạn ngày/km, WO lines, cost, kết quả | Duyệt theo hạn mức; hoàn tất/đóng; không reset lịch sớm |
| SCR-12 Sạc | kỳ/xe/trạm/status | Thời gian, kWh meter, SOC, tariff, phí, currency, đối soát | Nhập tay có nguồn; webhook dedupe; incomplete/disputed rõ |
| SCR-13 Chi phí | kỳ/scope/xe/loại/currency | Chứng từ, approved cost, TCO, cost/km, đối soát | Duyệt, ghi sổ, reversal; không cộng chéo tiền |
| SCR-14 Action List | scope/status/severity/assignee/component/sort | fingerprint, nguồn, code, count, first/last, due, assignee, resolution | GET/CSV/PATCH hiện có; quyền ghi riêng; key UUID |
| SCR-15 Vận hành dữ liệu | ngày/job/scope | trạng thái job, watermark, run, errors, revision, request rate/p95 | Xem runbook; replay/backfill ở công cụ operator, không lộ token |
| SCR-16 Tổ chức/quyền | country/tree/user/role | cây tenant, membership, grant, DENY/ALLOW, hiệu lực | Tạo/sửa G1; xem trước quyền; audit và review thu hồi |
| SCR-17 Import/export | loại dataset, file/schema/scope | preview, số dòng, lỗi dòng/field, checksum, manifest | Xác nhận commit batch theo mode; reject lỗi, không silent truncate |

## 3. Biểu mẫu bắt buộc

FM-01 Hồ sơ xe: VIN, organization/tenant, model/type, status; biển số nullable; owner/holder/manager riêng; pin hỗ trợ mảng. Nguồn master quyết định field read-only; sửa trường đồng bộ qua service chủ dữ liệu.

FM-02 Giao nhận: vehicle_id, driver_id, effective_from, effective_until nếu có, role, master; actual_received/returned, ODO/SOC, ảnh/ghi chú, xác nhận. Điều phối nhập thời gian có timezone; trả trước nhận bị chặn; bất đồng hiện trạng đưa review.

FM-03 Kiểm tra: template_id/version, xe, phân công, câu trả lời theo item type. Mục fail yêu cầu note/ảnh theo template; chữ ký liên kết bản nộp bất biến. Bản nộp sai phải có correction/version mới.

FM-04 WO: xe, issue/reminder, hạng mục, lịch, technician/vendor, line công/phụ tùng/dịch vụ, currency, kết quả. Duyệt lưu approver/hạn mức; thiếu kết quả không hoàn tất. Chi phí actual khác estimate có trường/line riêng nếu nghiệp vụ yêu cầu.

FM-05 Phiên sạc: xe/pin, nguồn, trạm/connector, start/end, start/end meter kWh, SOC nếu có, tariff version, invoice/currency. Manual thiếu meter cho phép nguồn INVOICE/MANUAL kèm lý do; không tự gán độ chính xác như EVSE_METER.

FM-06 Điều chỉnh dữ liệu: dataset/khóa, field cũ/mới, thời gian nghiệp vụ, lý do, chứng cứ, actor, phạm vi rebuild dự kiến. Chỉ quyền dữ liệu/operator; không cho sửa trực tiếp bảng báo cáo từ màn hình business.

## 4. Thông điệp và lỗi

Thiếu trường: gắn lỗi tại field và giữ dữ liệu đã nhập. Ngoài quyền: từ chối, không cho suy ra metric bị che. Trùng phân công: chỉ rõ xe và khoảng xung đột mà caller có quyền xem. Nguồn không sẵn sàng: 503 có retry; không tự đổi thành empty state. Vượt cap xuất: yêu cầu thu hẹp scope/thời gian, không tải file thiếu dòng. Xử lý null ảnh, null biển số và driver không có user_account là luồng hợp lệ.

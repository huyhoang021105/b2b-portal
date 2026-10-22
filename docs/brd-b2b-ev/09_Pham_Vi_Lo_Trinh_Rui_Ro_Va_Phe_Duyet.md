# Lộ trình, rủi ro, quyết định mở và phê duyệt

Phiên bản: 1.0 · Ngày: 22/10/2026 · Trạng thái: Dự thảo đầy đủ để thẩm định nghiệp vụ

## 1. Lộ trình theo cổng nghiệm thu

| Cổng | Kết quả phải có | Phụ thuộc / điều kiện mở cổng |
| --- | --- | --- |
| G0 Baseline báo cáo | Chốt KPI, quyền, đối soát source, runbook, freshness, replay, dashboard/API | DEC-01/08/09/13; không có rò scope hoặc số liệu sai trọng yếu |
| G1 Portal nghiệp vụ | Master contract; xe/driver/giao nhận; trip/ODO/pin; kiểm tra/issue/WO cơ bản | DEC-02..07/12; API tác nghiệp, audit, race handling, form được duyệt |
| G2 Năng lượng/tài chính | Sạc, biểu giá/đối soát, chi phí, bảo hành, kho/PO nếu cần | DEC-10/11/12/14; sandbox đối tác và owner tài chính |
| G3 Tối ưu/mobile | Booking, mobile/offline, tài sản phụ, tự động hóa | Nghiệp vụ G1 ổn định, chính sách offline và nguồn lực riêng |

Không ước lượng ngày công hoặc ngày go-live từ số lượng field. Sau baseline, đội triển khai phân rã story theo năng lực, khảo sát tích hợp, prototype và estimate có giả định. Mỗi release có dữ liệu migration, rollback, training và danh sách known issues.

## 2. Rủi ro và xử lý

| Mã | Rủi ro / tác động | Biện pháp / owner |
| --- | --- | --- |
| RSK-01 | Gộp sample và API gây KPI reporting sai | Chốt DEC-01, contract tests và dashboard label / PO |
| RSK-02 | ID lớn bị JS/Excel làm tròn, gán nhầm xe | Text ID, round-trip test, không cast float / frontend + dữ liệu |
| RSK-03 | SCD1 làm mất lịch sử tenant và replay lỗi | Temporal mapping, đóng băng path hoặc migration lịch sử có kiểm soát / kiến trúc |
| RSK-04 | Latest battery bị hiểu là lịch sử SOH | Thu raw/snapshot có hiệu lực, ghi coverage / telemetry |
| RSK-05 | Schema có bảng bị hiểu là chức năng đã xong | Phân nhãn HT/DL/ĐX; demo API/UI và bằng chứng riêng / BA |
| RSK-06 | Grafana datasource vượt quyền API | Isolation datasource/view/role, kiểm thử đa tenant / bảo mật |
| RSK-07 | Thiếu mapping pin/thiết bị thời gian | valid_from/to, quarantine unknown, kiểm thử tháo lắp / tích hợp |
| RSK-08 | Dữ liệu nguồn thiếu/không nhất quán | Profiling, đối soát reference, owner correction, không tự sửa master / dữ liệu |
| RSK-09 | Ghi SQL ngoài adapter gây cache stale | Controlled import và ledger cùng transaction; invalidate có kiểm chứng / vận hành |
| RSK-10 | Phạm vi mở rộng quá nhanh sang ERP/kho/mobile | Gating G0..G3; ký scope riêng, theo dõi dependency / PO |
| RSK-11 | Cờ sạc bị dùng làm số tiền thực | Meter/invoice và tariff version; phân biệt estimate / kế toán |
| RSK-12 | Ngưỡng query bị coi là chuẩn an toàn pin | Duyệt với nhà sản xuất, profile theo model, không tự động điều khiển xe / kỹ thuật |

## 3. Sổ quyết định cần chốt

| Mã | Chủ đề | Người quyết định đề xuất | Thông tin cần chốt | Hạn theo cổng |
| --- | --- | --- | --- | --- |
| DEC-01 | Định nghĩa reporting nghiệp vụ | PO + vận hành | Chọn OK/PARTIAL hay có snapshot; đổi tên/phiên bản field và dashboard | Trước chốt KPI G0 |
| DEC-02 | Master dữ liệu và quyền sửa | Kiến trúc + chủ nguồn | Xác định dịch vụ chủ xe/driver/assignment/tenant; field readonly và sync conflict | Trước G1 |
| DEC-03 | Lịch sử tổ chức và người giữ | BA + dữ liệu | Effective time cho ownership/holder/path; replay SCD1 và điều chuyển nội bộ | Trước G1 |
| DEC-04 | Quy tắc chồng phân công | Điều phối | Một master/xe hay nhiều DRIVER theo ca; quy tắc khoảng thời gian và exception | Trước ASN |
| DEC-05 | Ngưỡng an toàn pin theo model | Kỹ thuật + nhà sản xuất | Ngưỡng SOC/SOH/nhiệt/cờ bảo vệ, hysteresis/cooldown; không dùng query threshold như chứng nhận an toàn | Trước alert khách hàng |
| DEC-06 | Nguồn lịch sử SOH | Dữ liệu + telemetry | Snapshot hàng ngày hoặc raw lịch sử đủ coverage; không backfill giả | Trước trend pin |
| DEC-07 | Giao thức/scale và mapping thiết bị | Nhà cung cấp + tích hợp | ICD/protobuf/version firmware; scale năng lượng/capacity, timestamp, hiệu lực IMEI | Trước ingest production |
| DEC-08 | SLA và quy mô tải | PO + hạ tầng | Xe/message/s/người đồng thời, retention, p95, availability, RPO/RTO | Trước ký NFR |
| DEC-09 | IAM và Grafana đa khách hàng | Bảo mật + hạ tầng | SSO, lifecycle, datasource isolation; API grant không bảo vệ SQL trực tiếp | Trước production |
| DEC-10 | Nguồn sạc và biểu giá | Kế toán + đối tác sạc | CPO/EVSE API, kWh, tariff, thuế, currency, qua đêm, hoàn tiền | Trước G2 |
| DEC-11 | TCO và ghi nhận tài chính | Kế toán | CAPEX/OPEX/khấu hao, tỷ giá, kỳ khóa, tránh double-count | Trước CST |
| DEC-12 | Ngưỡng duyệt và phân tách nhiệm vụ | Khách hàng | Duyệt WO/PO/expense/stock; hạn mức và người thay thế | Trước nghiệp vụ liên quan |
| DEC-13 | Thu thập request log thật | Backend + vận hành | Writer/collector production; tenant attribution và bảo vệ PII | Trước report request thực |
| DEC-14 | Chính sách lưu giữ và file | Chủ dữ liệu + bảo mật | GPS/raw/audit/ảnh/chứng từ: mục đích, retention, masking, file cap | Trước production |
| DEC-15 | Múi giờ nhiều quốc gia | PO + khách hàng | Hiện tại +07; Indonesia và nước khác dùng timezone nào; phân bổ ngày/kỳ | Trước rollout đa quốc gia |

## 4. Kế hoạch chuyển đổi dữ liệu

Bước 1: chốt source of truth và mapping field; lấy extract có manifest/checksum, mask PII theo quyền. Bước 2: profiling duplicate/NULL/FK/timezone/enum; phân loại lỗi chặn và cảnh báo. Bước 3: import identity/tenant trước xe/driver và assignment; telemetry theo mapping hiệu lực; không nhập ground_truth làm dữ liệu sản xuất. Bước 4: build ngày theo pipeline, kiểm tra totals/rates/lineage. Bước 5: chạy song song báo cáo cũ–mới trên kỳ được chọn, giải trình chênh lệch định nghĩa. Bước 6: ký đối soát, khóa đợt dữ liệu, cutover với checkpoint/rollback. Bước 7: theo dõi freshness, lỗi ingest và truy cập trong hypercare theo thời hạn được ký.

## 5. Checklist bàn giao

Requirement và dictionary theo phiên bản; ma trận quyền và người cấp; script migration/rollback; bộ nguồn đã mask; API/schema contract; test/UAT evidence; hướng dẫn nghiệp vụ; runbook, SLA/calendar, owner trực; backup/restore report; secrets được bàn giao qua kênh quản trị; kế hoạch monitoring và support. Không ghi credential vào BRD.

## 6. Mẫu xác nhận

Phiên bản tài liệu: ____; hash gói: ____; phạm vi giai đoạn: ____; các DEC đã đóng: ____; ngoại lệ chấp nhận và ngày xử lý: ____; điều kiện release: ____.

Nhà tài trợ: ____ / ngày ____; Product Owner: ____ / ngày ____; quản lý vận hành: ____ / ngày ____; kỹ thuật/dữ liệu: ____ / ngày ____; QA/đại diện khách hàng: ____ / ngày ____; tài chính/bảo mật khi liên quan: ____ / ngày ____.

Mọi ô trên để trống có chủ ý. Tài liệu không tự gắn nhãn Approved hoặc UAT Passed.

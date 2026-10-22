# BRD sơ bộ 1.2 — Hồ sơ khảo sát BA cho dự án mới

Bản hiện hành phục vụ **thu thập và xác minh thông tin**, chưa chốt yêu cầu phát triển. Sáu chủ đề vẫn được giữ làm khung khảo sát: Fleet Overview, Organization/User, Error Report, Action List, Telemetry và IDP.

- [Word BRD sơ bộ](BRD_So_Bo_B2B_Xe_Dien.docx)
- [Excel hồ sơ dữ liệu, IDP và câu hỏi](Ho_So_Khao_Sat_Du_Lieu_IDP.xlsx)
- [HTML đọc nhanh](BRD_So_Bo_B2B_Xe_Dien.html)
- [Gói ZIP đầy đủ](Bo_Tai_Lieu_BRD_So_Bo_v1.2_Khao_Sat.zip)
- [Phụ lục đầy đủ trường dữ liệu](Phu_Luc_Kiem_Ke_Truong_Du_Lieu.md)

## Sáu tài liệu chính

1. [BRD sơ bộ — Bối cảnh, nhu cầu và phạm vi khảo sát](01_BRD_So_Bo.md)
2. [Hồ sơ nguồn, trường dữ liệu và khoảng trống thông tin](02_Nguon_Va_Ho_So_Du_Lieu.md)
3. [Hồ sơ khảo sát IDP, vai trò và quyền truy cập](03_IDP_Vai_Tro_Va_Phan_Quyen.md)
4. [Danh sách nhu cầu ứng viên và cách khai thác nghiệp vụ](04_Nhu_Cau_Ung_Vien_Theo_Chu_De.md)
5. [Bộ câu hỏi khảo sát, sổ vấn đề và mẫu biên bản](05_Cau_Hoi_Va_So_Xac_Minh.md)
6. [Kế hoạch phân tích tiếp theo và kiểm soát chất lượng hồ sơ](06_Ke_Hoach_Phan_Tich_Va_Quan_Ly_Tai_Lieu.md)

## Bản này có gì

12 nhu cầu ứng viên, 28 câu hỏi khảo sát, 8 vấn đề cần quyết định; role tham khảo Admin/Fleet Manager/Driver/Technician theo PDF Fleetio BRD-17 và mục 5. Ma trận quyền làm việc được đánh dấu V?/X?/chưa rõ, không gán thành quyền chính thức.

Kiểm kê 179 field JSON mảng, 30 field path metadata JSON object, 108 field raw theo message/path, 110 cột DDL của 8 bảng identity/authz, và 129 field API tham khảo theo ngữ cảnh. Mỗi nhóm giữ nguồn và giới hạn; số field không phải số chức năng/cột cần xây. Không thêm 206 field nghiệp vụ đề xuất của bản 1.0 vào bản hiện tại.

Excel gồm 16 sheet để cập nhật owner, định nghĩa, quyền sử dụng, người xác nhận và biên bản. Những ô thiếu thông tin được giữ trống hoặc chờ xác nhận, không điền giả dữ liệu nghiệp vụ.

## Thay đổi so với 1.1

Bỏ cách tiếp cận bài demo/triển khai đồ án; không dùng 21 yêu cầu bắt buộc, 33 UAT, công nghệ/token demo hoặc vai trò OPERATOR/VIEWER làm baseline cho dự án mới. Các bản cũ vẫn được giữ lịch sử. Chưa có tuyên bố Approved, UAT Passed hoặc chốt giải pháp.

## Sử dụng và cập nhật

Đọc BRD sơ bộ → xem dictionary/IDP → dùng câu hỏi làm việc với stakeholder → điền biên bản và xác nhận → cập nhật nhu cầu/quyết định → sau đó mới lập BRD được duyệt và yêu cầu chi tiết. Những ngưỡng/công thức/quy trình có trong project là bằng chứng tham khảo, không tự thành chính sách của khách hàng.

Công cụ tái sinh: `python3 docs/brd-b2b-ev/v1.2-khao-sat/tools/build_documents.py`. Nội dung chuẩn trong script; dữ liệu JSON/DDL được đọc từ nguồn. Sửa nội dung và câu trả lời trong script hoặc lưu workbook đã điền thành bản riêng trước khi tái sinh để tránh ghi đè. Word giữ sơ đồ nếu có dưới dạng mã; file được kiểm tra cấu trúc ZIP/XML, chưa render bằng Word/Excel thật.

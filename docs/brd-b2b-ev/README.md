# Bản hiện hành: BRD sơ bộ 1.2 — Giai đoạn khảo sát BA

Bản 1.2 dành cho BA đang thu thập dữ liệu và thông tin IDP/phân quyền của dự án mới. Sáu chủ đề là khung nghiên cứu, chưa phải phạm vi chức năng được duyệt.

- [Gói tài liệu khảo sát 1.2](v1.2-khao-sat/Bo_Tai_Lieu_BRD_So_Bo_v1.2_Khao_Sat.zip)
- [Word BRD sơ bộ](v1.2-khao-sat/BRD_So_Bo_B2B_Xe_Dien.docx)
- [Excel trường dữ liệu, role/permission và câu hỏi](v1.2-khao-sat/Ho_So_Khao_Sat_Du_Lieu_IDP.xlsx)
- [Hướng dẫn sử dụng hồ sơ](v1.2-khao-sat/README.md)
- [IDP và role tham khảo Fleetio](v1.2-khao-sat/03_IDP_Vai_Tro_Va_Phan_Quyen.md)

Bản mới có danh mục nguồn/trường, 12 nhu cầu ứng viên, 28 câu hỏi và 8 vấn đề cần xác nhận; role tham khảo Admin, Fleet Manager, Driver, Technician theo PDF. Chưa chốt MVP, Must, UI/API, KPI/ngưỡng, UAT hoặc giải pháp đăng nhập.

Bản [1.1 đồ án](v1.1-do-an/README.md) và các file 1.0 bên dưới chỉ giữ lịch sử. Không dùng phạm vi triển khai, role đề xuất hoặc tiêu chí nghiệm thu cũ làm baseline cho dự án mới. Công cụ sinh bản hiện hành: `v1.2-khao-sat/tools/build_documents.py`.

---

# Bộ tài liệu BRD B2B quản lý đội xe điện

Phiên bản 1.0 — 22/10/2026. Dự thảo đầy đủ để review; chưa ký duyệt và chưa chạy UAT.

## Bắt đầu từ đâu

- [Word tổng hợp](BRD_B2B_Xe_Dien_Tong_Hop.docx): toàn bộ tài liệu để chỉnh sửa và thẩm định.
- [Excel trường dữ liệu, yêu cầu và UAT](BRD_B2B_Xe_Dien_Data_Dictionary_UAT.xlsx): 9 sheet, có lọc và cố định header, ID giữ text.
- [HTML tổng hợp](BRD_B2B_Xe_Dien_Tong_Hop.html): đọc trong trình duyệt, có mục lục; có thể in/lưu PDF bằng trình duyệt.

## Thành phần

1. [BRD tổng thể — Nền tảng B2B quản lý đội xe điện](01_BRD_Tong_The.md)
2. [Danh mục yêu cầu chức năng chi tiết](02_Yeu_Cau_Chuc_Nang.md)
3. [Quy trình, trạng thái, quy tắc và phân quyền](03_Quy_Trinh_Quy_Tac_Va_Phan_Quyen.md)
4. [Từ điển dữ liệu nguồn và mô hình trường bổ sung](04_Tu_Dien_Du_Lieu.md)
5. [Phụ lục schema J1 — nguyên văn tài liệu nguồn](04A_Phu_Luc_Schema_J1.md)
6. [Phụ lục schema J2 — nguyên văn tài liệu nguồn](04B_Phu_Luc_Schema_J2.md)
7. [KPI, chất lượng dữ liệu và đối chiếu nguồn](05_KPI_Chat_Luong_Va_Doi_Chieu_Nguon.md)
8. [Đặc tả màn hình và biểu mẫu nghiệp vụ](06_Dac_Ta_Man_Hinh_Va_Bieu_Mau.md)
9. [Tích hợp, API và yêu cầu phi chức năng](07_Tich_Hop_API_Va_Phi_Chuc_Nang.md)
10. [Từ điển trường bản tin telemetry thô](04C_Tu_Dien_Ban_Tin_Tho.md)
11. [Kịch bản UAT và ma trận truy vết](08_UAT_Va_Ma_Tran_Truy_Vet.md)
12. [Lộ trình, rủi ro, quyết định mở và phê duyệt](09_Pham_Vi_Lo_Trinh_Rui_Ro_Va_Phe_Duyet.md)
13. [Nguồn tham chiếu, giới hạn bằng chứng và thuật ngữ](10_Nguon_Tham_Chieu_Va_Glossary.md)

## Quy mô bộ tài liệu

23 phân hệ; 69 yêu cầu; 179 trường quan sát từ JSON; 102 trường payload raw theo loại bản tin; 206 trường thiết kế bổ sung; 63 kịch bản UAT; 15 quyết định cần chốt. Ngoài ra có phụ lục schema J1/J2 nguyên văn nguồn.

Phân biệt HT (có mã/contract), DL (có dữ liệu/schema), ĐX (đề xuất), CXN (cần xác nhận). Các tính năng sạc, bảo trì, kho và chi phí không được gán là đã có chỉ vì có trường/bảng tham chiếu.

## Nguồn và giới hạn

Dựa vào project hiện tại, PDF Fleetio được cung cấp, datauat và telemetry_sample (2) trong Downloads. Không đưa giá trị PII/ciphertext/token vào tài liệu. Không sửa code ứng dụng, không chạy job/DB UAT. Số liệu profiling được tính từ file; contract và UAT cần thẩm định theo giai đoạn. Bản Word giữ sơ đồ dạng mã Mermaid có thể chỉnh sửa; chưa render thành ảnh. HTML có bảng cuộn ngang; Excel phù hợp để review bảng nhiều cột. Không có PDF xuất sẵn vì môi trường chưa có công cụ render PDF/Word.

## Sinh lại tài liệu

Chạy từ project: `python3 docs/brd-b2b-ev/tools/build_documents.py`. Script dùng thư viện chuẩn, đọc đúng các thư mục Downloads đã nêu. Nội dung gốc được quản lý trong script và các phụ lục nguồn; sửa Markdown trực tiếp rồi chạy lại script sẽ bị ghi đè, vì vậy phải cập nhật nội dung trong script khi muốn tái sinh đồng bộ Word/HTML/Excel. source_manifest.json và project_evidence_index.csv hỗ trợ đối chiếu nguồn.

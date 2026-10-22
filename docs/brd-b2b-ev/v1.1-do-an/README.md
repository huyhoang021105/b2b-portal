> Lịch sử phiên bản: tài liệu này dành cho đồ án/triển khai. Bản hiện hành cho giai đoạn khảo sát BA là [BRD sơ bộ 1.2](../v1.2-khao-sat/README.md); không dùng yêu cầu bắt buộc và UAT dưới đây làm baseline dự án mới.

# BRD 1.1 — Phạm vi đồ án sinh viên

Bản hiện hành đã thu gọn còn **6 phân hệ, 21 yêu cầu và 33 ca UAT**. Chỉ giữ Fleet Overview, Organization/User, Error Report, Action List, Telemetry và IDP. Có 190 dòng mô tả trường theo ngữ cảnh API/identity; không phải 190 cột DB mới cần tạo. Không yêu cầu triển khai lại phần project đã có.

- [Word tổng hợp](BRD_B2B_Xe_Dien_Tong_Hop.docx)
- [Excel dữ liệu, yêu cầu, IDP và UAT](BRD_B2B_Xe_Dien_Data_Dictionary_UAT.xlsx)
- [HTML đọc trên trình duyệt](BRD_B2B_Xe_Dien_Tong_Hop.html)
- [Tải toàn bộ gói 1.1](Bo_Tai_Lieu_BRD_B2B_Xe_Dien_v1.1_Do_An.zip)

## Bảy tài liệu nội dung

1. [BRD tổng thể — MVP báo cáo và giám sát xe điện](01_BRD_Pham_Vi_Do_An.md)
2. [Yêu cầu chức năng MVP sáu phân hệ](02_Yeu_Cau_Chuc_Nang.md)
3. [IDP tối giản, role, permission và quy tắc nghiệp vụ](03_IDP_Role_Permission_Va_Quy_Tac.md)
4. [Từ điển trường dữ liệu sáu phân hệ](04_Tu_Dien_Du_Lieu_MVP.md)
5. [Dữ liệu, API, báo cáo và cách trình diễn](05_Du_Lieu_API_Va_Cach_Demo.md)
6. [Kế hoạch UAT và truy vết yêu cầu MVP](06_UAT_Va_Truy_Vet.md)
7. [Kế hoạch hoàn thành, nguồn tham khảo và mở rộng sau đồ án](07_Ke_Hoach_Hoan_Thanh_Va_Mo_Rong.md)

## Quyết định giúp hoàn thành

Tận dụng backend + Grafana/API client; không bắt buộc frontend mới. Fleet/Org/User/Error/Telemetry là phần đọc; Action List có PATCH/CSV. IDP dùng token demo, 4 role cố định và seed/script cấp/thu hồi scope/write grant. Tham khảo BRD-17 và ma trận quyền của PDF Fleetio, phân biệt rõ thiết kế role với cơ chế đang có trong mã.

SSO, MFA, CRUD user/xe/tài xế, bảo trì, sạc, kho, chi phí, mobile và tích hợp thiết bị thực chỉ là hướng mở rộng; không có requirement/UAT bắt buộc trong 1.1. Bản 1.0 ở thư mục cha giữ làm tham khảo lịch sử, không còn là baseline đồ án.

## Chỉnh sửa và sinh lại

Nội dung chuẩn nằm trong tools/build_documents.py. Chạy `python3 docs/brd-b2b-ev/v1.1-do-an/tools/build_documents.py` từ project để sinh đồng bộ Markdown/Word/HTML/Excel/CSV/ZIP. Script đọc source DTO/schema để lấy tên field, không thay đổi code ứng dụng/DB. Sửa nội dung trong script trước khi sinh lại; chỉnh Markdown trực tiếp sẽ bị ghi đè.

UAT chưa thực thi; file Word/Excel được kiểm tra cấu trúc ZIP/XML, chưa xác minh bố cục bằng Word/Excel thật. Mermaid giữ dạng mã có thể chỉnh sửa. Không chứa dữ liệu cá nhân hoặc credential thật.

# BRD tổng thể — Nền tảng B2B quản lý đội xe điện

Phiên bản: 1.0 · Ngày: 22/10/2026 · Trạng thái: Dự thảo đầy đủ để thẩm định nghiệp vụ

## 1. Mục đích, đối tượng sử dụng và quản trị tài liệu

Bộ tài liệu định nghĩa sản phẩm B2B quản lý xe điện theo tổ chức đa cấp, kết nối dữ liệu xe–tài xế–phân công–hành trình–pin, kiểm soát chất lượng dữ liệu và hỗ trợ vận hành, bảo trì, sạc, chi phí. Đối tượng sử dụng: chủ sản phẩm, khách hàng doanh nghiệp, BA, UX, phát triển, QA, vận hành, quản lý dữ liệu và bộ phận tài chính.

Phạm vi khảo sát: mã nguồn backend, migration V1–V27, tài liệu quyết định và contract, dashboard Grafana, bộ sinh dữ liệu, fixtures và benchmark; PDF Fleetio do người dùng cung cấp; toàn bộ JSON UAT và telemetry mẫu được chỉ định. Đây là thiết kế yêu cầu, chưa phải biên bản ký duyệt hay chứng nhận hệ thống production.

| Nhãn | Cách hiểu |
| --- | --- |
| HT | Có bằng chứng trong mã nguồn/contract; không mặc định đã triển khai hoặc đã chạy đạt trên UAT |
| DL | Có trường hoặc dữ liệu mẫu; không mặc định có màn hình/API tác nghiệp |
| ĐX | Thiết kế bổ sung cho sản phẩm mục tiêu; cần phát triển và nghiệm thu |
| CXN | Quyết định còn cần chủ nghiệp vụ xác nhận |

Chủ tài liệu đề xuất: BA; chủ phạm vi: Product Owner; phê duyệt: nhà tài trợ, quản lý vận hành và đầu mối CNTT; đồng thẩm định: an toàn thông tin, tài chính, QA. Lịch sử 1.0: lập bộ tài liệu từ nguồn khảo sát ngày 22/10/2026. Mọi thay đổi sau thẩm định có change request, tác động đến yêu cầu, trường, UAT và phiên bản.

## 2. Bài toán nghiệp vụ

Dữ liệu tài sản, giao xe, tài xế, hành trình và pin nằm ở các nguồn khác nhau. Người vận hành cần xác định xe nào thuộc đơn vị nào tại thời điểm báo cáo, xe nào chưa có tài xế, thiết bị nào mất tín hiệu và xe nào có rủi ro pin. Dữ liệu đến muộn hoặc thay đổi người giữ có thể sửa số lịch sử. Các chỉ số cùng tên đang có định nghĩa khác nhau giữa bộ dữ liệu mẫu và API. Báo cáo tổ chức cha đã bao gồm con nên cộng các dòng gây đếm trùng.

Sản phẩm cần tạo một bức tranh thống nhất, truy ngược được nguồn, bảo vệ dữ liệu theo phạm vi được cấp; mở rộng thành chu trình kiểm tra–sự cố–bảo trì–chi phí và sạc điện khi có nguồn tích hợp.

## 3. Mục tiêu và chỉ số thành công

| Mã | Mục tiêu | Cách nghiệm thu |
| --- | --- | --- |
| BO-01 | Thống nhất số lượng và trạng thái xe | Fleet và telemetry cùng mẫu số theo ngày/scope; đối soát đầy đủ các fixture |
| BO-02 | Phát hiện thiếu dữ liệu và rủi ro pin | Phân biệt chưa lắp, chưa từng gửi, mất liên lạc, thiếu metric; kiểm tra SOH 80/79,9 và nhiệt 55/55,1 |
| BO-03 | Đúng quyền tổ chức | Toàn bộ ca truy cập chéo scope, SELF_ONLY và DENY phải đạt |
| BO-04 | Lịch sử có thể giải trình | Có run ID, phiên bản và dấu thời gian; dữ liệu muộn cập nhật có kiểm soát |
| BO-05 | Quản lý trọn vòng vận hành | Nghiệm thu luồng nhận xe, kiểm tra, sự cố, sửa chữa, trả xe và ghi nhận chi phí ở giai đoạn mở rộng |
| BO-06 | Giảm thời gian xử lý tồn đọng | Đo baseline 4 tuần trước rollout; mục tiêu cải thiện do vận hành ký, chưa tự đặt số tiết kiệm |

Không sử dụng số xe 168 của bộ UAT làm năng lực thiết kế hoặc quy mô thương mại. Quy mô tải và SLA production phải khảo sát riêng.

## 4. Phạm vi theo giai đoạn

G0 — Củng cố hiện trạng: backend báo cáo, Grafana, phân quyền scope, snapshot/rollup, telemetry, action list, request report, lineage, replay/backfill, giám sát. Nghiệm thu bằng môi trường kiểm thử và nguồn dữ liệu có kiểm soát.

G1 — Portal tác nghiệp: hồ sơ xe, tài xế, phân công/bàn giao, chuyến đi/ODO, hồ sơ pin và thiết bị, kiểm tra đầu/cuối ca, issue kỹ thuật, bảo trì/work order cơ bản, nhập/xuất và thông báo. CRUD cần API tác nghiệp mới hoặc tích hợp dịch vụ chủ dữ liệu; backend reporting không tự trở thành master.

G2 — Quản trị năng lượng và chi phí: phiên sạc/trạm sạc, sổ chi phí, bảo hành, lịch sử bảo trì, phụ tùng/kho/mua hàng theo nhu cầu thực tế, tích hợp kế toán và nhà cung cấp.

G3 — Tối ưu: đặt xe dùng chung, mobile/offline, quản lý lốp/thiết bị khác, tự động hóa, phân tích thay thế tài sản. Không đưa điều khiển khóa xe từ xa vào MVP. Có bảng vehicle_command trong schema chỉ chứng minh thiết kế lưu trữ; triển khai lệnh thực phải có đánh giá nghiệp vụ và an toàn riêng.

## 5. Stakeholder và trách nhiệm

| Vai trò | Quyết định / trách nhiệm |
| --- | --- |
| Nhà tài trợ / chủ doanh nghiệp | Ngân sách, phạm vi, tiêu chí thành công |
| Product Owner / BA | Ưu tiên, định nghĩa chỉ số, duyệt luồng và trường |
| Quản lý đội xe | Hồ sơ tài sản, tiếp nhận, điều chuyển, ngừng khai thác |
| Điều phối / quản lý chi nhánh | Phân công, bàn giao, theo dõi thiếu xe/tài xế |
| Tài xế | Kiểm tra xe, xác nhận nhận/trả, báo sự cố; chỉ dữ liệu được giao |
| Quản lý bảo trì / kỹ thuật viên | Kế hoạch, xử lý lỗi, phiếu công việc và nghiệm thu |
| Thủ kho / mua hàng | Chứng từ vật tư, tồn kho, PO và nhận hàng |
| Kế toán | Biểu giá, đối soát sạc/chi phí, chứng từ và phân bổ |
| Quản trị tổ chức | Tài khoản, vai trò, phạm vi và vòng đời quyền |
| Vận hành CNTT / dữ liệu | Pipeline, replay/backfill, chất lượng nguồn, phục hồi |
| QA / đầu mối khách hàng | Kiểm thử, lưu bằng chứng, xác nhận nghiệm thu |

## 6. Mô hình tổ chức và quyền dữ liệu

Tổ chức pháp nhân (organization) khác node tenant. Node có country, parent và path, có thể là REGION/BRANCH/DEPARTMENT; node gốc có thể không có org_unit_type. Xe có owning tenant; driver có branch hoặc owning path; chủ sở hữu, người giữ và đơn vị quản lý là các khái niệm khác nhau, không gộp owner/holder/manager.

Quyền là giao của hành động được cho phép và phạm vi dữ liệu còn hiệu lực. SELF_ONLY chỉ node; SELF_AND_CHILDREN node và con; GLOBAL vẫn chọn scope trong truy vấn. Bộ lọc client chỉ thu hẹp. Kiểm tra quyền trước aggregate, paging, export và mỗi lệnh ghi. DENY ưu tiên hơn ALLOW. ID đối tượng và actor gửi từ client không tạo quyền. Phân quyền tài xế theo phân công là thiết kế G1, khác các grant báo cáo hiện có.

## 7. Bối cảnh và trách nhiệm hệ thống

```mermaid
flowchart LR
    M["Identity / nguồn xe và tài xế"] --> I["Tiếp nhận và kiểm tra định danh"]
    T["Thiết bị pin / xe / GPS"] --> I
    I --> S["Nguồn chuẩn hóa và sự kiện"]
    S --> P["Pipeline snapshot / rollup / revision"]
    P --> R["API báo cáo có scope"]
    P --> G["Grafana hiện có"]
    R --> U["Portal tác nghiệp đề xuất"]
    U --> B["Dịch vụ nghiệp vụ chủ dữ liệu đề xuất"]
    B --> S
    C["Nhà cung cấp sạc / kế toán đề xuất"] --> B
```

Reporting chịu trách nhiệm tính và trình bày dữ liệu, không ghi đè tùy ý master bên ngoài. Bảng nguồn trong V1 gồm nhiều miền nghiệp vụ nhưng không đủ chứng minh chức năng của dịch vụ hiện tại. Frontend riêng trong frontend.md là đề xuất đã dừng; Grafana là phương án hiện có. Thiết kế portal trong bộ BRD là phạm vi mới.

## 8. Giả định, phụ thuộc và loại trừ

Nguồn UAT là ảnh dữ liệu, không có đủ lịch sử mọi thuộc tính; telemetry mẫu là dữ liệu tự sinh; tọa độ không phải bằng chứng hành trình thực. SOH lịch sử không thể suy từ bảng latest ghi đè. Datauat không kèm toàn bộ identity/authz; cần dữ liệu tham chiếu chính thức khi tích hợp. Nhận diện xe dùng ID, VIN là thuộc tính đối chiếu; VIN mẫu có giá trị ngắn nên không áp quy tắc đúng 17 ký tự lên toàn bộ dữ liệu legacy.

Không mặc định gồm thanh toán, xuất hóa đơn điện tử, chứng nhận an toàn pin, tối ưu tuyến, dự báo AI, vận hành trạm sạc hoặc ứng dụng tài xế offline. Tính năng có liên quan được mô tả thành backlog khi chưa có hợp đồng nguồn và người chịu trách nhiệm.

## 9. Phê duyệt và quản lý thay đổi

Mỗi requirement có ID, actor, tiền điều kiện, luồng, ngoại lệ, dữ liệu, quy tắc và acceptance criteria. Đề xuất thay đổi phải nêu lý do, tác động scope/data/API/report/UAT, người quyết định và release. Baseline chỉ khóa sau khi các điểm CXN trọng yếu đã được xử lý. Biên bản ký phải ghi phiên bản/hash, phạm vi G0/G1/G2/G3 và danh sách ngoại lệ còn mở.

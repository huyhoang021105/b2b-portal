# Danh sách nhu cầu ứng viên và cách khai thác nghiệp vụ

Phiên bản 1.2 · Ngày 22/10/2026 · Giai đoạn: thu thập thông tin và phân tích sơ bộ · Chưa phê duyệt nghiệp vụ

## 1. Cách sử dụng

Các mục NC là phát biểu sơ bộ để kiểm tra với stakeholder. Chúng chưa được phê duyệt, chưa phân loại Must/Should, chưa ấn định release và không được dùng làm backlog triển khai mặc định. Không ép bên nghiệp vụ phải dùng KPI/workflow đã có trong project. Sau trao đổi, có thể sửa, gộp hoặc loại bỏ một nhu cầu dựa trên bằng chứng.

| Mã BA | Chủ đề | Nhu cầu/giả thuyết | Cơ sở gợi ý | Khoảng trống | Câu hỏi liên kết |
| --- | --- | --- | --- | --- | --- |
| NC-FLT-01 | Fleet Overview | Có thể cần biết quy mô và trạng thái đội xe theo đơn vị để ra quyết định quản lý | vehicle.status,tenant,organization; PDF hồ sơ xe | Chưa có người sử dụng hoặc quyết định được mô tả | CH-FLT-01; CH-FLT-02 |
| NC-FLT-02 | Fleet Overview | Có thể cần hiểu biến động xe và tình trạng phân công theo thời điểm | asset_assignment; snapshot/rollup tham khảo | Chưa chốt định nghĩa hoạt động/chưa gán/biến động | CH-FLT-03; CH-FLT-04 |
| NC-ORG-01 | Organization/User | Có thể cần nhìn cấu trúc tổ chức và danh tính liên quan để xác định trách nhiệm | organization,tenant,user_membership | Chưa có AS-IS cơ cấu quản lý chính thức | CH-ORG-01; CH-ORG-02 |
| NC-ORG-02 | Organization/User | Có thể cần theo dõi trạng thái user và phạm vi được tiếp cận | user_account,app_role,role assignment | Chưa chốt nhóm user, thông tin cá nhân và mục đích theo dõi | CH-ORG-03; CH-ORG-04 |
| NC-ERR-01 | Error Report | Có thể cần hiểu vấn đề/lỗi xảy ra ở đâu và ảnh hưởng ra sao | request/error report trong project | Khái niệm Error chưa được khách hàng xác nhận | CH-ERR-01; CH-ERR-02 |
| NC-ERR-02 | Error Report | Có thể cần so sánh tần suất/mức độ lỗi để ưu tiên xử lý | component,category,code,duration trong nguồn tham khảo | Chưa chốt phân loại, thời gian và người ra quyết định | CH-ERR-03; CH-ERR-04 |
| NC-ACT-01 | Action List | Có thể cần biết những việc/ca đang cần hành động và ai chịu trách nhiệm | error_case; PDF Issue/Work Order làm gợi ý | Không đồng nhất Action List với error_case khi chưa phỏng vấn | CH-ACT-01; CH-ACT-02 |
| NC-ACT-02 | Action List | Có thể cần theo dõi quá trình giải quyết và bằng chứng hoàn tất | case status/assignee/due_at trong project | Chưa chốt workflow, hạn xử lý, vai trò đóng và mở lại | CH-ACT-03; CH-ACT-04 |
| NC-TEL-01 | Telemetry | Có thể cần biết trạng thái đo và độ đầy đủ dữ liệu xe/pin để đánh giá tình hình | telemetry sample,device map,latest battery | Chưa chốt realtime/lịch sử, reporting và mẫu số | CH-TEL-01; CH-TEL-02 |
| NC-TEL-02 | Telemetry | Có thể cần nhận biết dữ liệu hoặc thông số bất thường và phản ứng phù hợp | SOH,nhiệt,ODO,data_status trong mẫu | Chưa có ngưỡng/độ trễ và chính sách cảnh báo được duyệt | CH-TEL-03; CH-TEL-04 |
| NC-IDP-01 | IDP | Cần tìm hiểu ai được tiếp cận dữ liệu/hành động nào, trong phạm vi nào | PDF BRD-17/mục 5; user nêu có IDP | Vai trò PDF là khung tham khảo, chưa là catalog chính thức | CH-IDP-01; CH-IDP-02 |
| NC-IDP-02 | IDP | Cần tìm hiểu cách cấp, đổi, hết hạn và thu hồi quyền theo trách nhiệm | PDF quyền tối thiểu; role/grant schema | Chưa có người duyệt và quy trình chính thức | CH-IDP-03; CH-IDP-04 |


## 2. Phiếu cần bổ sung cho mỗi nhu cầu

Ghi: người nêu nhu cầu; vai trò và bối cảnh; tình huống đang gặp; mục tiêu/ra quyết định; cách làm hiện tại; đầu vào/đầu ra; dữ liệu cần; phạm vi quyền; tần suất; ví dụ thực/ngoại lệ; lợi ích kỳ vọng; ảnh hưởng nếu không có; độ ưu tiên do ai xác nhận; nguồn và biên bản; trạng thái sau trao đổi. Không dùng một tên màn hình để thay toàn bộ thông tin này.

Mẫu câu hỏi: “Anh/chị cần biết điều gì để quyết định việc gì, trong tình huống nào, hiện tại đang làm bằng cách nào, và nếu thiếu thông tin thì ảnh hưởng ra sao?”. Tiếp theo mới hỏi cần xem số liệu/chi tiết gì và ai được tiếp cận.

## 3. Cách thu thập AS-IS

Chọn một tình huống thật thuộc từng chủ đề → ghi người kích hoạt → ghi bước và hệ thống đang dùng → xác định đầu vào/đầu ra → hỏi ngoại lệ và việc phải làm ngoài hệ thống → người tham gia kiểm tra lại biên bản. Nếu chưa có quy trình hiện hữu vì dự án hoàn toàn mới, ghi rõ “chưa có AS-IS hệ thống”; khảo sát cách làm thủ công và mục tiêu mong muốn thay vì tự vẽ một quy trình đã tồn tại.

Không chuyển luồng status của ErrorCaseStatus.java thành workflow đã duyệt. Không kết luận mọi Technician xử lý error case phần mềm chỉ vì PDF cho Technician thực hiện Issue. Không coi Driver là người dùng báo cáo nếu chưa có tài khoản/mục đích.

## 4. Ví dụ xử lý một phát hiện chưa thống nhất

Nguồn sample định nghĩa “vehicles_reporting” dựa vào OK/PARTIAL, còn contract daily trong project có thể đếm row latest hợp scope kể cả row MISSING. BA ghi hai định nghĩa, nguồn và tác động; hỏi người sử dụng muốn đo khả năng nhận dữ liệu, độ đầy đủ hay chất lượng. Chưa chọn route/công thức làm chuẩn cho dự án mới. Kết quả buổi trao đổi có thể dẫn đến đổi tên chỉ số hoặc tách hai chỉ số.

Tương tự, ngưỡng SOH<80% và nhiệt>55°C chỉ là giá trị trong nguồn kỹ thuật tham khảo, chưa là chính sách bảo dưỡng/an toàn/cảnh báo của khách hàng. Cần biết loại pin/model, người chịu trách nhiệm và hành động sau cảnh báo trước khi đề xuất yêu cầu.

## 5. Nội dung dành cho bước phân tích tiếp theo

Sau khi nhu cầu được xác nhận mới hình thành yêu cầu nghiệp vụ, quy tắc chính thức, scope sản phẩm, yêu cầu chức năng, dữ liệu/field được sử dụng và tiêu chí chấp nhận phù hợp. UI, API, SLA, phân trang, xuất CSV và kịch bản UAT là đầu ra bước sau nếu nhu cầu dẫn đến chúng; không phải thông tin BA buộc phải biết khi mới có field/IDP.

# BRD sơ bộ — Bối cảnh, nhu cầu và phạm vi khảo sát

Phiên bản 1.2 · Ngày 22/10/2026 · Giai đoạn: thu thập thông tin và phân tích sơ bộ · Chưa phê duyệt nghiệp vụ

## 1. Mục đích của tài liệu tại thời điểm hiện tại

Tài liệu phục vụ BA đang thu thập thông tin cho một dự án B2B quản lý xe điện mới. Điểm xuất phát là danh mục trường dữ liệu, dữ liệu mẫu, thông tin IDP/phân quyền và project tham khảo. Chưa có đủ bằng chứng về người sử dụng thực tế, vấn đề ưu tiên, quy trình vận hành, chỉ số quản trị hoặc quyết định đầu tư để lập một BRD đã chốt yêu cầu.

Vì vậy đây là BRD sơ bộ đi kèm hồ sơ khảo sát. Tài liệu trả lời: đang biết gì, biết từ đâu, chưa biết gì, cần hỏi ai và cần xác minh thế nào. Các trường chưa có thông tin được ghi “Chưa xác định/Cần xác nhận”, không tự điền bằng giả định.

Bản 1.2 thay thế cách sử dụng các bản 1.0/1.1: không dùng phạm vi MVP, yêu cầu bắt buộc, tài khoản demo hay kịch bản nghiệm thu của bản cũ để đại diện nhu cầu dự án mới. Nội dung kỹ thuật cũ chỉ có thể dùng làm ví dụ sau khi được xác minh phù hợp.

## 2. Bối cảnh đã được cung cấp

BA đang khảo sát nền tảng B2B quản lý xe điện, có thể tiếp cận các trường dữ liệu và hệ thống danh tính/phân quyền. Sáu chủ đề tiếp tục được nghiên cứu gồm Fleet Overview, Organization/User, Error Report, Action List, Telemetry và IDP. Việc giữ sáu chủ đề là giới hạn nghiên cứu hiện tại, chưa có nghĩa khách hàng đã duyệt sáu module để xây dựng.

Có dữ liệu xe/tài xế/phân công và telemetry mẫu; có schema identity/authz và các tài liệu/mã project. Dữ liệu chứng minh một số thông tin có thể lưu hoặc trao đổi, không chứng minh tất cả thông tin đó có chất lượng tốt, được phép sử dụng hoặc cần hiển thị trong sản phẩm.

## 3. Bài toán kinh doanh — còn cần khảo sát

| Nội dung cần hình thành | Điều đã biết | Phần còn thiếu |
| --- | --- | --- |
| Đơn vị đặt hàng và người quyết định | Có dự án B2B quản lý xe điện mới | Tên đơn vị, người tài trợ, người phê duyệt nhu cầu |
| Vấn đề hiện tại | Có nhiều nhóm dữ liệu liên quan xe và danh tính | Người dùng đang khó ở đâu, tần suất và hậu quả thực tế |
| Mục tiêu kinh doanh | Có định hướng tìm hiểu báo cáo/giám sát/phân quyền | Mục tiêu được người phụ trách nghiệp vụ xác nhận; cách đo thành công |
| Người dùng | Có user, role, tenant trong nguồn tham khảo | Chức danh thực tế, nhóm người sử dụng, đơn vị và nhiệm vụ |
| Cách làm hiện tại | Chưa có mô tả quy trình khách hàng | Các bước AS-IS, công cụ, đầu vào/đầu ra, điểm đau và ngoại lệ |
| Quy mô và bối cảnh sử dụng | File UAT có thể dùng khảo sát cấu trúc | Xe/người dùng thực tế, quốc gia/múi giờ, tần suất ra quyết định |
| Hệ thống liên quan | Có IDP/phân quyền và các nguồn dữ liệu tham khảo | Hệ thống chủ dữ liệu, hợp đồng truy cập và ranh giới trách nhiệm |

Giả thuyết khảo sát: người phụ trách đội xe có thể cần một bức tranh xe theo đơn vị; người quản trị có thể cần kiểm soát ai thấy/thao tác dữ liệu nào; đơn vị vận hành có thể cần theo dõi dữ liệu thiếu và lỗi. Các phát biểu này chưa phải vấn đề hoặc lợi ích đã được khách hàng xác nhận.

## 4. Phạm vi khảo sát ban đầu

| Chủ đề | Nội dung cần tìm hiểu | Điều chưa chốt |
| --- | --- | --- |
| Fleet Overview | Ý nghĩa số xe, trạng thái, phân công, thời điểm và tổ chức | Người dùng thực, KPI nào cần thiết, định nghĩa xe đang hoạt động |
| Organization/User | Tổ chức pháp nhân, đơn vị, membership và user | Cấu trúc quản trị thực tế và loại báo cáo cần dùng |
| Error Report | “Lỗi” nghiệp vụ hay lỗi phần mềm/thiết bị, nguồn và người xem | Ranh giới đối tượng lỗi, cách phân loại và mục tiêu báo cáo |
| Action List | Công việc/ca cần theo dõi, người chịu trách nhiệm, quyền thao tác | Có phải chỉ là error case, cần workflow gì, ai đóng/xác nhận |
| Telemetry | Dữ liệu đo, đơn vị, thời gian, thiết bị, độ mới và chất lượng | Mức realtime/lịch sử, cảnh báo cần dùng, nguồn đo tin cậy |
| IDP | Danh tính, role, permission, scope, vòng đời quyền | Danh mục chính thức, quy trình cấp/thu hồi, hệ thống thực thi |

Ngoài phạm vi khảo sát đợt này: thiết kế chi tiết bảo trì, sạc, kho, chi phí, mobile và tối ưu điều hành. Không coi các mục đó là đã bị khách hàng loại bỏ vĩnh viễn; chỉ chưa thu thập ở đợt hiện tại.

## 5. Stakeholder cần xác định

| Nhóm cần tìm đầu mối | Vai trò trong khảo sát | Tình trạng |
| --- | --- | --- |
| Người đặt hàng/chủ sản phẩm | Xác định bài toán, ưu tiên, người quyết định | Chưa có tên/người phê duyệt |
| Đại diện quản lý/vận hành xe | Giải thích cách đếm xe, trạng thái và quyết định sử dụng báo cáo | Cần xác định người đại diện |
| Người dùng báo cáo/làm việc với ca lỗi | Mô tả AS-IS, ngoại lệ, quyền xem/ghi | Cần xác định; không tự gán OPERATOR/VIEWER |
| Chủ dữ liệu xe/tài xế/tổ chức | Giải thích trường, lịch sử, chất lượng và quyền cung cấp | Cần chỉ định data owner |
| Chủ hệ thống IDP/bảo mật | Cung cấp role/permission thực tế, scope và quy trình phê duyệt | Có thông tin IDP nhưng chưa có catalog chính thức trong gói nguồn |
| Chủ nền telemetry/tích hợp | Giải thích protocol, mapping, timestamp và hệ số đo | Cần xác nhận nguồn production và người chịu trách nhiệm |

Nhóm trên là đối tượng cần tiếp cận, không phải danh sách nhân sự/vai trò đã được tổ chức ký duyệt.

## 6. Đầu ra phù hợp của đợt khảo sát

Danh mục nguồn và trường có nguồn gốc; bảng định nghĩa nghiệp vụ đang mở; hồ sơ IDP có phân biệt điều quan sát với điều chưa xác minh; danh sách nhu cầu ứng viên sáu chủ đề; sổ câu hỏi và quyết định; biên bản trao đổi và bản đồ stakeholder. Kết thúc đợt khảo sát khi các đầu mối đã rà soát thông tin nền và các khoảng trống quan trọng đã được xử lý hoặc có kế hoạch bổ sung được thống nhất.

Đây là tiêu chí chất lượng hồ sơ khảo sát. Chưa lập tiêu chí nghiệm thu phần mềm, số lượng chức năng phải xây, thời gian đáp ứng hoặc cam kết triển khai.

## 7. Quy ước bằng chứng và trạng thái

QS = quan sát được trong một nguồn cụ thể; CB = bối cảnh người yêu cầu cung cấp; GT = giả thuyết cần kiểm chứng; TK = tham khảo/gợi ý; XN = đã có xác nhận nghiệp vụ kèm người xác nhận, ngày và biên bản. Hiện chưa tự gắn XN cho quy tắc/role/KPI nào chỉ vì có trong code hoặc mẫu. Một vấn đề được ghi “chờ xác nhận” là phần công việc BA còn lại, không phải sự thiếu hoàn thiện của việc biên soạn.

Không chốt công nghệ, UI, API, token demo, Grafana, cách seed, mô hình SSO hoặc giới hạn dữ liệu như giải pháp bắt buộc. Các quyết định này thuộc giai đoạn phân tích/thiết kế sau khi nhu cầu và bối cảnh được xác minh.

# Kế hoạch phân tích tiếp theo và kiểm soát chất lượng hồ sơ

Phiên bản 1.2 · Ngày 22/10/2026 · Giai đoạn: thu thập thông tin và phân tích sơ bộ · Chưa phê duyệt nghiệp vụ

## 1. Công việc BA có thể làm ngay

Kiểm kê nguồn/field và ghi điểm chưa hiểu; tìm đầu mối nghiệp vụ/data owner/IDP; dùng bảng role PDF để hỏi về trách nhiệm thực tế; thu tình huống AS-IS và ví dụ dữ liệu đã ẩn danh; liên kết nhu cầu–câu hỏi–bằng chứng; cập nhật định nghĩa và sổ quyết định sau trao đổi. Không cần có sẵn prototype, API hoặc UAT để hoàn thành đợt này.

## 2. Các bước chuyển từ khảo sát sang BRD được duyệt

| Bước | Thông tin đầu vào | Đầu ra cần đạt |
| --- | --- | --- |
| Thu thập | File, metadata, PDF tham khảo, trao đổi ban đầu | Source register, dictionary, danh sách stakeholder/câu hỏi |
| Xác minh | Chủ dữ liệu và người sử dụng giải thích tình huống | Biên bản, định nghĩa field/role, giới hạn và ngoại lệ |
| Phân tích nhu cầu | Vấn đề, người dùng, dữ liệu và chính sách đã xác nhận | Mục tiêu kinh doanh, nhu cầu rõ và lý do ưu tiên |
| Thống nhất phạm vi | Các phương án và phụ thuộc đủ rõ | Phạm vi được người có thẩm quyền chấp thuận, giả định còn mở |
| Chi tiết hóa | Phạm vi và quy tắc nghiệp vụ đã duyệt | Yêu cầu chức năng, dữ liệu sử dụng, tiêu chí chấp nhận phù hợp |

Không dùng bảng này làm cam kết thứ tự waterfall cứng; có thể quay lại bổ sung thông tin khi phát hiện mâu thuẫn. Giai đoạn hiện tại đang ở thu thập/xác minh.

## 3. Checklist chất lượng hồ sơ khảo sát

Mọi thông tin có nguồn hoặc nhãn giả thuyết; không lẫn schema/code project với hệ thống thật của khách hàng; mọi field trong file đã có mục kiểm kê; kiểu JSON/DDL và ý nghĩa nghiệp vụ được tách; role PDF giữ nhãn tham khảo; không có quyền chính thức được tự gán; câu hỏi mở có mã và đầu mối cần tìm; không có dữ liệu cá nhân/token trong gói chia sẻ; nhu cầu ứng viên chưa bị gắn ưu tiên/release/acceptance; các xác nhận thực tế có người/ngày/biên bản.

Đây là kiểm tra tài liệu, không phải UAT hệ thống. Không có trạng thái Pass/Fail chức năng hoặc claim hệ thống đáp ứng nghiệp vụ trong bản này.

## 4. Truy vết và cập nhật

Mã SRC chỉ nguồn; NC chỉ nhu cầu ứng viên; CH chỉ câu hỏi; VD chỉ vấn đề cần quyết định; ROLE-TK/PER-TK chỉ mục tham khảo; IDP-QS chỉ điều quan sát kỹ thuật. Trường dữ liệu được định danh bằng nguồn/thực thể/tên field, không chỉ tên field đơn lẻ. Sau khi nhận trả lời, cập nhật Excel, biên bản và nội dung BRD tương ứng.

Trạng thái gợi ý cho thông tin: chưa thu thập → đã thu thập/chờ xác minh → đã xác nhận hoặc cần điều chỉnh/không áp dụng. Việc đổi trạng thái do bằng chứng, không do BA tự tin hoặc một test kỹ thuật chạy đạt.

Phiên bản 1.2 là bản khảo sát hiện hành. Bản 1.1 dành cho triển khai đồ án và 1.0 phạm vi rộng được giữ lịch sử, không dùng làm baseline nghiệp vụ của dự án mới. Khi có đủ xác nhận, lập phiên bản mới kèm nguồn/biên bản và thay đổi phạm vi đã thống nhất.

## 5. Điều chưa lập ở đợt này

Chưa chốt BRD final, danh mục Must, backlog triển khai, giải pháp xác thực/token, UI/API, workflow đầy đủ, ngưỡng SOH/nhiệt, công thức KPI chuẩn, SLA, lịch phát triển, UAT hoặc go-live. Các nội dung này sẽ hình thành từ nhu cầu và chính sách đã xác nhận; không xóa hoặc sửa hệ thống hiện có chỉ vì đang viết lại tài liệu khảo sát.

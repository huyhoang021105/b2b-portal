from pathlib import Path
import ast,csv,json,re,html,zipfile,hashlib,collections
from xml.sax.saxutils import escape
OUT=Path(__file__).resolve().parents[1];ROOT=OUT.parents[2];DOWN=Path('/home/tts/Downloads')
DOCS=[]
def table(headers,rows):
 return '| '+' | '.join(headers)+' |\n| '+' | '.join(['---']*len(headers))+' |\n'+''.join('| '+' | '.join(str(v).replace('|',' / ').replace('\n',' ') for v in r)+' |\n' for r in rows)
def write(name,title,body):
 text=f'# {title}\n\nPhiên bản 1.2 · Ngày 22/10/2026 · Giai đoạn: thu thập thông tin và phân tích sơ bộ · Chưa phê duyệt nghiệp vụ\n\n'+body.strip()+'\n'
 (OUT/name).write_text(text);DOCS.append((name,title,text))
source_defs=[
['SRC-01','Người dùng mô tả bối cảnh dự án','Trao đổi hiện tại','BA đang thu thập dữ liệu cho dự án mới; biết trường dữ liệu và IDP/phân quyền; 6 chủ đề quan tâm','Xác nhận bối cảnh từ người yêu cầu; chưa có phỏng vấn các bên nghiệp vụ'],
['SRC-02','datauat','/home/tts/Downloads/datauat','Xe, tài xế, phân công: cấu trúc và giá trị quan sát','Ảnh dữ liệu; không đủ kết luận quy trình, trường bắt buộc hoặc chủ dữ liệu'],
['SRC-03','telemetry_sample (2)','/home/tts/Downloads/telemetry_sample (2)','ODO, trip, pin latest, mapping thiết bị, raw và ground truth','Dữ liệu tự sinh; quy tắc generator không phải quyết định nghiệp vụ'],
['SRC-04','Schema project','src/main/resources/db/migration/V1__source_schemas.sql','Thực thể/cột identity, authz và dữ liệu liên quan','DDL tham khảo; chưa xác nhận schema hệ thống nguồn hiện hành'],
['SRC-05','Mã và contract project','src/main/java/com/company/report/access; docs/w5-*-query-contract.md','Cơ chế scope/permission và ví dụ báo cáo','Tham chiếu kỹ thuật; không mặc định là AS-IS khách hàng hoặc TO-BE dự án mới'],
['SRC-06','PDF Fleetio tiếng Việt','/home/tts/Downloads/BRD_Tham_Khao_Fleetio_Tieng_Viet.pdf','BRD-17 và mục 5: User/Role/Permission và ma trận tham khảo','Nguồn gợi ý khai thác yêu cầu, không là danh mục role/quyền chính thức'],
['SRC-07','Bộ BRD 1.0/1.1 đã lập','docs/brd-b2b-ev; v1.1-do-an','Lịch sử biên soạn và gợi ý đã tạo','Không dùng các vai trò đề xuất/định nghĩa MVP/UAT cũ làm dữ kiện đã xác nhận']]
write('01_BRD_So_Bo.md','BRD sơ bộ — Bối cảnh, nhu cầu và phạm vi khảo sát',r'''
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
''')
write('02_Nguon_Va_Ho_So_Du_Lieu.md','Hồ sơ nguồn, trường dữ liệu và khoảng trống thông tin',r'''
## 1. Danh mục nguồn và giới hạn sử dụng

'''+table(['ID','Nguồn','Vị trí','Thông tin có thể khai thác','Giới hạn bằng chứng'],source_defs)+r'''

## 2. Ý nghĩa của “toàn bộ trường dữ liệu” ở giai đoạn này

Danh mục kèm theo kiểm kê toàn bộ field xuất hiện trong các file JSON được chỉ định và payload raw telemetry, có cả field lồng trong danh sách GPS. Các bảng identity/authz trọng tâm được kiểm kê theo DDL V1 trong project; các field API đã đối chiếu ở bản trước chỉ nằm ở sheet tham khảo kỹ thuật. Tính đầy đủ chỉ nằm trong các nguồn này, không khẳng định đã có toàn bộ dữ liệu doanh nghiệp, schema đang chạy hoặc catalog IDP production.

Danh mục trường là tài sản khảo sát, không là danh sách cột cần tạo hoặc field bắt buộc có trên giao diện. Việc cùng một tên field xuất hiện ở nguồn và API không đủ kết luận đó là cùng một định nghĩa nghiệp vụ. Không nhập 206 field thiết kế bảo trì/sạc/kho/chi phí ở bản 1.0 vào hồ sơ hiện hành.

## 3. Cách đọc từ điển và bổ sung thông tin

| Thuộc tính cần quản lý | Cách điền trong đợt này |
| --- | --- |
| Tên trường vật lý / thực thể | Giữ nguyên theo file hoặc DDL, có nguồn để tra |
| Kiểu quan sát / kiểu khai báo | Tách JSON suy từ mẫu và kiểu SQL khai báo; không trộn |
| Định nghĩa nghiệp vụ | Định nghĩa gợi ý từ tên/code chỉ là TK; chủ dữ liệu cần xác nhận |
| Giá trị NULL / enum | Ghi điều quan sát; 0% NULL không suy ra bắt buộc, enum mẫu không suy ra danh mục đầy đủ |
| Bắt buộc / điều kiện sử dụng | DDL có thể khai báo NOT NULL; quy tắc nghiệp vụ vẫn cần phỏng vấn |
| Đơn vị / hệ số / thời gian | Ghi theo generator/schema nếu có; xác nhận protocol thực tế trước dùng |
| Nguồn gốc và chủ dữ liệu | Nguồn file có thể xác định; data owner và source of truth còn để mở |
| Quyền xem / sửa / xuất | Cần ma trận IDP theo đối tượng và mục đích; không suy từ việc field tồn tại |
| Phân loại dữ liệu | Sàng lọc sơ bộ thông tin cá nhân/vị trí/định danh; chính sách cần chủ dữ liệu duyệt |
| Mục đích nghiệp vụ / người dùng | Chưa đủ thông tin: điền sau phỏng vấn, không tự suy từ tên dashboard |
| Trạng thái xác minh | QS/TK/chờ xác nhận, có người và ngày khi nhận xác nhận thực tế |

Excel có cột owner, định nghĩa được xác nhận và tham chiếu biên bản để BA điền dần. Các ô trống là có chủ ý. Không đưa token, email đầy đủ, ciphertext hoặc danh sách thông tin cá nhân thực vào ví dụ tài liệu.

## 4. Quan hệ có thể khảo sát từ dữ liệu

Xe có ID/VIN, trạng thái, tổ chức và tenant. Tài xế có thể tồn tại không có user_account; cần xác nhận mối quan hệ giữa driver và user. Phân công có vehicle_id/driver_id/role và khoảng hiệu lực; dữ liệu không tự chứng minh giới hạn số tài xế/xe cùng lúc. Telemetry có vehicle_id, mapping thiết bị, thời gian đo, chất lượng và một số dữ liệu pin. IDP có tài khoản, membership, role assignment và direct permission grant theo schema tham khảo.

Đây là mô hình liên hệ sơ bộ để kiểm tra khóa và hỏi data owner; chưa phải ERD mục tiêu đã thiết kế. Nếu mapping thiết bị hiện chỉ có ảnh hiện tại, chưa đủ suy ra xe sở hữu bản tin cũ sau tháo/lắp pin hoặc đổi thiết bị.

## 5. Các khoảng trống dữ liệu quan trọng

GAP-01 Thiếu catalog role/permission và policy chính thức của IDP hiện hành. GAP-02 Thiếu nguồn identity/authz thực tế kèm data owner và thời gian hiệu lực. GAP-03 Chưa có AS-IS người dùng và cách ra quyết định. GAP-04 Thiếu định nghĩa nghiệp vụ chuẩn cho hoạt động xe, reporting, missing và lỗi. GAP-05 Latest pin không đủ lịch sử SOH; sample là dữ liệu tự sinh. GAP-06 Chưa có hợp đồng scale/timezone/protocol thiết bị thực. GAP-07 Chưa biết retention, quyền chia sẻ, masking và phạm vi xuất dữ liệu. GAP-08 Chưa xác minh source of truth giữa owner/holder/manager và các path. GAP-09 Chưa rõ Error Report/Action List có cùng phục vụ nhóm vận hành hay khác nghiệp vụ. GAP-10 Chưa có quy mô, ưu tiên, giá trị kinh doanh và người phê duyệt.

## 6. Những điều có thể kiểm tra ngay bằng hồ sơ

Kiểm kê field/kiểu/NULL; đối chiếu khóa và tham chiếu; xác định trường toàn NULL hoặc có giá trị lạ; so tên field giữa nguồn; liệt kê khác biệt định nghĩa và đơn vị; ghi câu hỏi cần owner trả lời. Chỉ ghi kết quả thực sự tính được. Kiểm tra tính hợp lệ kỹ thuật không thay thế xác nhận nghiệp vụ.

Ví dụ cần chú ý: ID số lớn có nguy cơ mất chính xác khi chuyển qua spreadsheet/client; VIN legacy có thể ngắn hơn 17 ký tự; plate có thể NULL; driver không tài khoản không mặc định là lỗi. Việc chấp nhận hoặc xử lý từng loại cần quy tắc và owner quyết định, không tự sửa nguồn để khớp suy đoán.
''')
role_refs=[['ROLE-TK-01','Admin','Quản trị người dùng, vai trò và quyền; cấu hình phạm vi tổ chức','PDF BRD-17 và mục 5','Tên/nhóm trách nhiệm tham khảo; chưa có mã role chính thức'],['ROLE-TK-02','Fleet Manager','Theo dõi đội xe và sử dụng thông tin để quản lý trong đơn vị phụ trách','PDF mục 2 và mục 5','Cần xác nhận quyền xem dữ liệu kỹ thuật/người dùng của đơn vị'],['ROLE-TK-03','Driver','Người vận hành xe; có thể cần xem thông tin liên quan xe hoặc công việc được giao','PDF mục 2 và mục 5','Chưa xác nhận có tài khoản portal; driver trong dữ liệu không đồng nhất user'],['ROLE-TK-04','Technician','Người kỹ thuật; có thể cần xem thông số hoặc xử lý vấn đề thuộc trách nhiệm','PDF mục 2 và mục 5','Không suy mọi Technician được ghi mọi ca lỗi hệ thống']]
pdf_matrix=[['Hồ sơ xe','X','X','V','V'],['Kiểm tra','X','X','X','V'],['Issue','X','X','X','X'],['Work Order','X','X','V','X'],['Báo cáo chi phí','X','X','–','–'],['Quản lý quyền','X','–','–','–']]
permission_drafts=[
['PER-TK-01','Fleet Overview','Xem tổng quan/danh sách xe','Tổ chức, chi nhánh hoặc xe được liên hệ','PDF mục 5 quyền hồ sơ xe; TK áp dụng cho báo cáo','Ai được xem tổng toàn đội và từng xe?'],
['PER-TK-02','Organization/User','Xem thông tin tổ chức/người dùng','Đơn vị phụ trách; mức chi tiết cá nhân','PDF BRD-17; TK phạm vi cụ thể','Có được xem tên/email/trạng thái của user khác không?'],
['PER-TK-03','Error Report','Xem thống kê và chi tiết lỗi','Loại lỗi và đơn vị chịu trách nhiệm','TK: PDF không mô tả Error Report dự án này','Lỗi hệ thống hay xe, ai cần biết chi tiết?'],
['PER-TK-04','Action List','Xem, nhận, phân công hoặc cập nhật công việc/ca','Đối tượng được giao hoặc trong đơn vị','TK, không đồng nhất Issue/WO với case phần mềm','Có những hành động nào và ai có quyền đóng/chuyển người xử lý?'],
['PER-TK-05','Telemetry','Xem thông số tổng hợp/chi tiết/vị trí','Xe/đơn vị; loại field và lịch sử','TK theo nguyên tắc scope PDF BRD-17','Driver có được thấy lịch sử/GPS ngoài ca? Technician thấy xe nào?'],
['PER-TK-06','IDP','Xem/cấp/sửa/thu hồi quyền','Tổ chức hoặc phạm vi ủy quyền quản trị','PDF mục 5: Admin được quản lý quyền; TK áp dụng','Ai duyệt, ai thực hiện và có giới hạn tự cấp quyền không?'],
['PER-TK-07','Liên phân hệ','Xuất dữ liệu','Cùng scope và mức chi tiết được phê duyệt','TK, quyền xuất cần hỏi riêng','Có quyền xuất độc lập với xem không? Cần che field nào?']]
# V? / X? are inquiry hypotheses, not grants. No role codes or policies are created.
role_matrix=[
['Fleet Overview — xem','V?','V?','V? xe được giao','V? xe phụ trách','Chờ khảo sát; không tương đương quyền hồ sơ xe'],
['Organization/User — xem','V?','V? đơn vị phụ trách','Chưa rõ','Chưa rõ','Chờ xác nhận mức chi tiết và dữ liệu cá nhân'],
['Error Report — xem','V?','V? nếu có trách nhiệm','Chưa rõ','V? nếu là lỗi kỹ thuật liên quan','Cần chốt nghĩa “Error” trước'],
['Action List — xem/cập nhật','X?','X? theo trách nhiệm','Chưa rõ','X? việc được giao','Chưa xác nhận workflow, loại case và phê duyệt'],
['Telemetry — xem','V?','V? theo đơn vị','V? xe được giao','V? xe phụ trách','Mỗi nhóm field/lịch sử/GPS có thể khác quyền'],
['IDP — quản lý quyền','X?','Chưa cấp trong mẫu PDF','Chưa cấp trong mẫu PDF','Chưa cấp trong mẫu PDF','Mẫu PDF dành Admin; chính sách dự án còn chờ xác nhận'],
['Xuất dữ liệu','Chưa rõ','Chưa rõ','Chưa rõ','Chưa rõ','Không suy quyền xuất từ quyền xem']]
idp_observations=[
['IDP-QS-01','Có user_account, organization, tenant, membership, app_role, permission, user_role_assignment, user_permission_grant trong DDL','V1 schema','QS: cấu trúc project; không là role catalog của khách hàng'],
['IDP-QS-02','Scope mode trong schema gồm SELF_ONLY/SELF_AND_CHILDREN/GLOBAL','V1 user_role_assignment','QS: enum tham khảo; ý nghĩa tổ chức và người được cấp cần xác nhận'],
['IDP-QS-03','Adapter đọc report lấy scope từ role assignment còn hiệu lực','PostgresScopeGrantReader','QS: hành vi project; chưa chứng minh hệ thống IDP khách hàng kiểm quyền theo cách này'],
['IDP-QS-04','Direct permission grant có ALLOW/DENY; checker write ưu tiên DENY trong country/scope','PostgresPermissionGrantReader; PermissionChecker','QS: một cơ chế cụ thể, không gán thành chính sách toàn hệ thống mới'],
['IDP-QS-05','Permission report:error-case:write xuất hiện trong checker','PermissionChecker.java','QS: mã tham khảo sẵn có, không phải tên permission bắt buộc cho dự án mới'],
['IDP-QS-06','keycloak_sub/keycloak_realm có trong user_account','V1 schema','QS: liên kết định danh trong DDL; chưa xác nhận provider/SSO hoặc cách đăng nhập thực tế']]
write('03_IDP_Vai_Tro_Va_Phan_Quyen.md','Hồ sơ khảo sát IDP, vai trò và quyền truy cập',r'''
## 1. Cơ sở lựa chọn vai trò

Theo chỉ dẫn của người yêu cầu, role và permission được tham khảo từ BRD_Tham_Khao_Fleetio_Tieng_Viet.pdf trong Downloads. Nguồn sử dụng là BRD-17 và mục 5 ma trận phân quyền mẫu. PDF tự ghi ma trận là đề xuất; tài liệu hiện tại dùng nó làm khung hỏi và phân tích, không coi là danh mục quyền đã được tổ chức phê duyệt.

Bốn tên vai trò tham khảo là Admin, Fleet Manager, Driver và Technician. Bộ ADMIN/MANAGER/OPERATOR/VIEWER của bản 1.1 không tiếp tục dùng làm giả định nền. Không tạo mã role, tài khoản demo hoặc grant khi biên soạn hồ sơ khảo sát.

## 2. Danh mục vai trò tham khảo

'''+table(['ID tham chiếu BA','Vai trò','Trách nhiệm gợi ý','Nguồn','Tình trạng'],role_refs)+r'''

ID ROLE-TK chỉ phục vụ truy vết tài liệu, không phải role_code của hệ thống. Vai trò nghiệp vụ có thể ánh xạ nhiều role kỹ thuật, hoặc ngược lại; cần catalog thực tế để xác định. Một người có thể mang nhiều vai trò, nhưng điều đó và cách hợp nhất quyền vẫn phải hỏi.

## 3. Ma trận gốc trong PDF để đối chiếu

Ký hiệu theo PDF: X=thực hiện, V=xem, –=không cấp. Toàn bộ bảng dưới đây là ma trận mẫu của tài liệu tham khảo.

'''+table(['Nghiệp vụ PDF','Admin','Fleet Manager','Driver','Technician'],pdf_matrix)+r'''

Kiểm tra, Work Order và báo cáo chi phí trong bảng chỉ được giữ để hiểu cách PDF phân tách vai trò. Chúng không trở thành phạm vi chức năng dự án mới. Quyền “Hồ sơ xe” không tự bằng quyền tổng hợp toàn đội; Issue không tự bằng error case phần mềm; quản lý người dùng không tự bằng xem mọi dữ liệu cá nhân.

## 4. Khung quyền cần làm rõ cho sáu chủ đề

'''+table(['ID BA','Đối tượng','Hành động cần khảo sát','Phạm vi cần làm rõ','Nguồn/mức độ','Câu hỏi trọng tâm'],permission_drafts)+r'''

Các ID PER-TK là mục khảo sát, không phải API permission_code. “Xem, tạo, sửa, xóa, phân công, đóng, xuất, cấp/thu hồi” là danh sách hành động cần đối chiếu theo đối tượng, không là cam kết tất cả phải triển khai.

### 4.1. Ma trận làm việc để trao đổi stakeholder

V?/X? là giả thuyết nên thảo luận, không phải quyền đã cấp. “Chưa rõ” không có nghĩa cho phép hay từ chối. Các phạm vi xe được giao/xe phụ trách/đơn vị là hướng cần xác nhận, không phải policy đang chạy.

'''+table(['Đối tượng/hành động','Admin','Fleet Manager','Driver','Technician','Tình trạng'],role_matrix)+r'''

Không nạp bảng này vào IDP. Sau phỏng vấn, mỗi ô được cập nhật thành quyết định có điều kiện, scope, field được thấy, người duyệt và biên bản. Quyền xem dữ liệu tổng hợp, chi tiết, lịch sử, vị trí và xuất file có thể cần tách; chưa biết thì giữ mở.

## 5. Những gì quan sát được trong project

'''+table(['ID','Quan sát','Nguồn','Giới hạn'],idp_observations)+r'''

IDP cần được khảo sát riêng hai phần: nhận diện danh tính và quyết định/thực thi quyền. Chưa rõ policy nằm ở IDP, dịch vụ phân quyền hay từng ứng dụng. Không mặc định token map demo, direct grant của project hoặc framework cụ thể là giải pháp của dự án mới.

## 6. Vòng đời quyền cần thu thập — chưa phải AS-IS đã xác minh

Thu thập các bước thực tế khi tạo danh tính, tham gia tổ chức, đề nghị quyền, phê duyệt, thực thi, đổi vị trí/đơn vị, cấp quyền tạm thời, khóa/thu hồi và rà soát định kỳ. Với từng bước hỏi ai yêu cầu, ai duyệt, ai ghi vào hệ thống, mất bao lâu và lưu bằng chứng gì. Chưa có thông tin để vẽ quy trình hiện tại chính thức.

Các tình huống khai thác: một người thuộc hai đơn vị; vai trò chồng lấn; xe điều chuyển tenant; tài xế không có user; kỹ thuật viên ngoài doanh nghiệp; Admin theo một tổ chức hay toàn hệ thống; quyền hết hạn; người nghỉ việc nhưng phiên đăng nhập còn; quyền xem được nhưng không được xuất. Đây là câu hỏi chính sách, chưa phải test case đã có expected.

## 7. Thông tin cần xin từ đầu mối IDP

Catalog role code/name/description; catalog permission và resource/action; mapping role→permission; user→role→organization/scope có thời hạn; đặc quyền và ủy quyền; quy tắc xung đột/ALLOW/DENY; field-level/export policy; điều kiện account/membership active; vòng đời đăng nhập/thu hồi; nhật ký và người phê duyệt. Đề nghị cung cấp metadata hoặc bản đã ẩn danh; không cần token hoặc mật khẩu.

Khi chưa có catalog chính thức, giữ role PDF ở nhãn TK và các quan sát schema/code ở nhãn QS. Không tự nâng hai loại nguồn thành xác nhận nghiệp vụ của khách hàng.
''')
needs=[
['NC-FLT-01','Fleet Overview','Có thể cần biết quy mô và trạng thái đội xe theo đơn vị để ra quyết định quản lý','vehicle.status,tenant,organization; PDF hồ sơ xe','Chưa có người sử dụng hoặc quyết định được mô tả','CH-FLT-01; CH-FLT-02'],
['NC-FLT-02','Fleet Overview','Có thể cần hiểu biến động xe và tình trạng phân công theo thời điểm','asset_assignment; snapshot/rollup tham khảo','Chưa chốt định nghĩa hoạt động/chưa gán/biến động','CH-FLT-03; CH-FLT-04'],
['NC-ORG-01','Organization/User','Có thể cần nhìn cấu trúc tổ chức và danh tính liên quan để xác định trách nhiệm','organization,tenant,user_membership','Chưa có AS-IS cơ cấu quản lý chính thức','CH-ORG-01; CH-ORG-02'],
['NC-ORG-02','Organization/User','Có thể cần theo dõi trạng thái user và phạm vi được tiếp cận','user_account,app_role,role assignment','Chưa chốt nhóm user, thông tin cá nhân và mục đích theo dõi','CH-ORG-03; CH-ORG-04'],
['NC-ERR-01','Error Report','Có thể cần hiểu vấn đề/lỗi xảy ra ở đâu và ảnh hưởng ra sao','request/error report trong project','Khái niệm Error chưa được khách hàng xác nhận','CH-ERR-01; CH-ERR-02'],
['NC-ERR-02','Error Report','Có thể cần so sánh tần suất/mức độ lỗi để ưu tiên xử lý','component,category,code,duration trong nguồn tham khảo','Chưa chốt phân loại, thời gian và người ra quyết định','CH-ERR-03; CH-ERR-04'],
['NC-ACT-01','Action List','Có thể cần biết những việc/ca đang cần hành động và ai chịu trách nhiệm','error_case; PDF Issue/Work Order làm gợi ý','Không đồng nhất Action List với error_case khi chưa phỏng vấn','CH-ACT-01; CH-ACT-02'],
['NC-ACT-02','Action List','Có thể cần theo dõi quá trình giải quyết và bằng chứng hoàn tất','case status/assignee/due_at trong project','Chưa chốt workflow, hạn xử lý, vai trò đóng và mở lại','CH-ACT-03; CH-ACT-04'],
['NC-TEL-01','Telemetry','Có thể cần biết trạng thái đo và độ đầy đủ dữ liệu xe/pin để đánh giá tình hình','telemetry sample,device map,latest battery','Chưa chốt realtime/lịch sử, reporting và mẫu số','CH-TEL-01; CH-TEL-02'],
['NC-TEL-02','Telemetry','Có thể cần nhận biết dữ liệu hoặc thông số bất thường và phản ứng phù hợp','SOH,nhiệt,ODO,data_status trong mẫu','Chưa có ngưỡng/độ trễ và chính sách cảnh báo được duyệt','CH-TEL-03; CH-TEL-04'],
['NC-IDP-01','IDP','Cần tìm hiểu ai được tiếp cận dữ liệu/hành động nào, trong phạm vi nào','PDF BRD-17/mục 5; user nêu có IDP','Vai trò PDF là khung tham khảo, chưa là catalog chính thức','CH-IDP-01; CH-IDP-02'],
['NC-IDP-02','IDP','Cần tìm hiểu cách cấp, đổi, hết hạn và thu hồi quyền theo trách nhiệm','PDF quyền tối thiểu; role/grant schema','Chưa có người duyệt và quy trình chính thức','CH-IDP-03; CH-IDP-04']]
question_specs=[
('FLT','Quản lý/vận hành xe',[
('Ai xem tổng quan và sẽ quyết định điều gì từ đó?','Ví dụ báo cáo đang dùng, quyết định cụ thể, tần suất và vấn đề gặp phải'),
('“Tổng xe”, “xe hoạt động” và các trạng thái đang có nghĩa gì?','Quy tắc tính, trạng thái tính/không tính, mốc thời gian và ví dụ biên'),
('Phân công xe/tài xế thay đổi thế nào và có lịch sử không?','Một ca/xe nhiều driver, hiệu lực, xe chưa gán, data owner'),
('Biến động cần theo ngày, kỳ hay sự kiện tiếp nhận/điều chuyển?','Ví dụ chuyển nội bộ, thu hồi, xe rời phạm vi; cách cộng theo cây')]),
('ORG','Chủ tổ chức và IDP',[
('Organization, tenant, chi nhánh và phòng ban ánh xạ cơ cấu thực tế thế nào?','Sơ đồ tổ chức, định nghĩa node, ví dụ tên/loại đã ẩn danh'),
('Ai quản lý dữ liệu tại từng cấp, có nhiều pháp nhân/quốc gia không?','Chủ dữ liệu, quyền chéo đơn vị và scope quản trị'),
('Những nhóm người dùng nào có tài khoản; driver/technician có luôn là user không?','Nhóm danh tính và liên kết membership, trường hợp không tài khoản'),
('Cần xem trường user nào, vì mục đích gì và ai được phép thấy?','Danh mục field, mục đích theo dõi active/login và quyền xem/xuất')]),
('ERR','Đại diện vận hành và chủ hệ thống',[
('Error Report nói đến lỗi phần mềm, dữ liệu, thiết bị, xe hay sự cố nghiệp vụ?','Phân loại đối tượng và ví dụ lỗi thực, ranh giới báo cáo'),
('Lỗi đến từ nguồn nào, ai sở hữu, có nguyên nhân và tác động không?','Log/schema mẫu đã mask; nguồn thời gian, mã lỗi và owner'),
('Người dùng cần phân tích theo mức độ, đơn vị, thành phần hay khoảng thời gian nào?','Ví dụ cách ưu tiên, người quyết định và mức chi tiết'),
('Có dùng error rate/latency không; định nghĩa tử/mẫu số và cách gộp là gì?','Công thức, loại outcome, đơn vị duration, cách xử lý thiếu log')]),
('ACT','Người tiếp nhận và người xử lý công việc',[
('Action List là danh sách loại việc/ca nào và phát sinh từ đâu?','Ví dụ việc thực, nguồn tạo, liên hệ Error Report/Telemetry'),
('Ai tiếp nhận, phân công và chịu trách nhiệm; có chuyển ca/ủy quyền không?','Chức danh, quyền theo đơn vị/cá nhân, ngoại lệ mất người xử lý'),
('Một việc đi qua những trạng thái nào, ai được đóng/mở lại?','AS-IS các bước, sự kiện kích hoạt, lý do và bằng chứng hoàn tất'),
('Có hạn/SLA/escalation không; theo giờ thực hay giờ làm việc?','Chính sách đã ban hành nếu có; lịch/ngoại lệ, người phê duyệt')]),
('TEL','Chủ telemetry/thiết bị và người sử dụng',[
('Nguồn đo, thiết bị và mapping xe/pin có lịch sử hiệu lực không?','Protocol/version, thời gian đo/nhận, khóa mapping và data owner'),
('Người dùng cần dữ liệu realtime hay báo cáo lịch sử; “có báo tin” là gì?','Độ mới mong muốn, mẫu số, trạng thái missing/stale/partial và mục đích sử dụng'),
('Đơn vị/hệ số SOC, SOH, điện áp, dòng, nhiệt, ODO được xác định ở đâu?','ICD/protocol hoặc xác nhận từ người sở hữu nguồn; không chỉ generator'),
('Ngưỡng bất thường/cảnh báo do ai quyết định và dẫn đến hành động nào?','Quy tắc theo loại pin/model, chính sách phê duyệt; lịch sử đủ để tính')]),
('IDP','Chủ IDP/bảo mật và người phê duyệt quyền',[
('Bốn vai trò PDF có tương ứng chức danh thực không; catalog role chính thức là gì?','Role code/name/description, người chịu trách nhiệm; thay đổi so với PDF'),
('Role→permission và user→role→scope được quản lý/thực thi ở đâu?','Catalog resource/action, mapping, hiệu lực, field/export policy và cơ chế scope'),
('Ai đề nghị, ai duyệt, ai cấp/thu hồi; xử lý nghỉ việc/chuyển đơn vị thế nào?','AS-IS vòng đời quyền và nhật ký/biên bản hoặc ví dụ đã ẩn danh'),
('Nhiều role, grant trực tiếp, DENY, quyền tạm và phiên đã đăng nhập được xử lý thế nào?','Chính sách xung đột và thu hồi có hiệu lực; ví dụ ngoài scope')]),
('GEN','Người đặt hàng/chủ sản phẩm',[
('Vấn đề nào cần giải quyết trước và ai chịu tác động?','Vấn đề hiện tại có ví dụ/khối lượng, tác động và người xác nhận'),
('Mục tiêu kinh doanh và bằng chứng thành công mong muốn là gì?','Mục tiêu có thể đo; chưa cần tự đặt target hiệu năng'),
('Ai có quyền duyệt nhu cầu, phạm vi và quyết định dữ liệu/phân quyền?','Danh sách đầu mối, cơ chế quyết định và bên liên quan'),
('Quy mô sử dụng, dữ liệu nhạy cảm, giới hạn tiếp cận và nguồn lực hiện có là gì?','Bối cảnh hệ thống, tần suất, privacy/retention và ràng buộc thực tế')])]
questions=[]
for code,owner,items in question_specs:
 for i,(q,evidence) in enumerate(items,1):questions.append([f'CH-{code}-{i:02}',owner,q,evidence,'Chưa thu thập','','','',''])
write('04_Nhu_Cau_Ung_Vien_Theo_Chu_De.md','Danh sách nhu cầu ứng viên và cách khai thác nghiệp vụ',r'''
## 1. Cách sử dụng

Các mục NC là phát biểu sơ bộ để kiểm tra với stakeholder. Chúng chưa được phê duyệt, chưa phân loại Must/Should, chưa ấn định release và không được dùng làm backlog triển khai mặc định. Không ép bên nghiệp vụ phải dùng KPI/workflow đã có trong project. Sau trao đổi, có thể sửa, gộp hoặc loại bỏ một nhu cầu dựa trên bằng chứng.

'''+table(['Mã BA','Chủ đề','Nhu cầu/giả thuyết','Cơ sở gợi ý','Khoảng trống','Câu hỏi liên kết'],needs)+r'''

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
''')
# Decision questions are separate from interviews; no fabricated approvals.
issues=[
['VD-01','Mục tiêu và người duyệt','Có chủ đề dữ liệu, chưa có bài toán được đại diện nghiệp vụ xác nhận','CH-GEN-01; CH-GEN-02; CH-GEN-03','Chưa chốt','','',''],
['VD-02','Danh mục role thực tế','PDF là nguồn tham khảo theo người yêu cầu; cần xác nhận áp dụng/điều chỉnh','CH-IDP-01; CH-IDP-02','Chưa chốt','','',''],
['VD-03','Nghĩa Error Report và Action List','Không chắc chỉ là lỗi phần mềm và ca xử lý như project','CH-ERR-01; CH-ACT-01','Chưa chốt','','',''],
['VD-04','Định nghĩa Fleet/reporting và phạm vi','Nguồn khác nhau không đủ xác định KPI cần dùng','CH-FLT-02; CH-FLT-04; CH-TEL-02','Chưa chốt','','',''],
['VD-05','Ownership và mapping lịch sử','Cần xác minh owner/holder/manager, driver/user và thiết bị/pin','CH-FLT-03; CH-ORG-03; CH-TEL-01','Chưa chốt','','',''],
['VD-06','Đơn vị đo và cảnh báo','Scale generator và threshold code chưa là chính sách dữ liệu/cảnh báo thực','CH-TEL-03; CH-TEL-04','Chưa chốt','','',''],
['VD-07','Field-level và quyền xuất','PDF quyền chung chưa trả lời dữ liệu cá nhân, vị trí và export','CH-ORG-04; CH-IDP-02; CH-GEN-04','Chưa chốt','','',''],
['VD-08','Cơ chế thu hồi/xung đột quyền','Có schema/code tham khảo; chính sách thực tế chưa được ghi nhận','CH-IDP-03; CH-IDP-04','Chưa chốt','','','']]
write('05_Cau_Hoi_Va_So_Xac_Minh.md','Bộ câu hỏi khảo sát, sổ vấn đề và mẫu biên bản',r'''
## 1. Thứ tự khảo sát gợi ý

Trao đổi với người đặt hàng để có vấn đề, người sử dụng và người duyệt; tiếp theo gặp chủ dữ liệu và chủ IDP để đối chiếu field/role/scope; sau đó đi vào tình huống từng chủ đề. Có thể thu thập song song khi có đầu mối; không đặt deadline hoặc lịch triển khai khi chưa biết nguồn lực.

## 2. Câu hỏi phỏng vấn và bằng chứng cần thu

Các cột người trả lời/ngày/biên bản/kết luận để trống cho BA điền sau cuộc trao đổi. “Chưa thu thập” không có nghĩa đã được trả lời bằng nội dung trong code.

'''+table(['ID','Đầu mối cần tìm','Câu hỏi','Bằng chứng cần nhận','Trạng thái','Người trả lời','Ngày','Biên bản','Kết luận'],questions)+r'''

## 3. Sổ vấn đề/quyết định đang mở

'''+table(['ID','Chủ đề','Điều cần quyết định','Câu hỏi liên quan','Trạng thái','Người quyết định','Ngày','Kết luận/biên bản'],issues)+r'''

## 4. Mẫu biên bản trao đổi

Mã buổi: ____; ngày: ____; người tham gia và vai trò thực tế: ____; mục tiêu: ____; nguồn được xem: ____.

Phát biểu nghiệp vụ nguyên nghĩa: ____; ví dụ thực và ngoại lệ: ____; trường dữ liệu/role liên quan: ____; vấn đề còn khác nhau: ____; nhu cầu NC liên quan: ____; câu hỏi CH đã trả lời: ____.

Kết luận đã được người tham gia xác nhận: ____; nội dung chưa thống nhất: ____; người chịu trách nhiệm bổ sung và thời điểm đã thống nhất: ____; người kiểm tra biên bản và ngày: ____.

Không ghi “đã duyệt” nếu mới ghi chép suy luận của BA. Tách lời người tham gia, quan sát dữ liệu và khuyến nghị của BA.

## 5. Mẫu xác nhận định nghĩa trường/chỉ số

Field/chỉ số: ____; ngữ cảnh nghiệp vụ: ____; người dùng/mục đích: ____; source of truth và data owner: ____; kiểu/đơn vị: ____; null nghĩa gì: ____; giá trị hợp lệ/bắt buộc có điều kiện: ____; công thức/cửa sổ thời gian nếu có: ____; quyền xem/sửa/xuất: ____; trường hợp biên: ____; người xác nhận/ngày/biên bản: ____.

## 6. Mẫu phân quyền sau khảo sát

Role nghiệp vụ và mã thực tế: ____; người dùng/nhóm đối tượng: ____; resource: ____; action: ____; scope: ____; field/độ chi tiết/lịch sử: ____; hiệu lực: ____; điều kiện/ngoại lệ: ____; cách hợp nhất/xung đột quyền: ____; người đề nghị/duyệt/thực thi: ____; nguồn chính sách/biên bản: ____.

Mẫu này sẽ thay các ô V?/X? bằng quyết định thực tế. Không lấy ma trận tham khảo PDF làm bằng chứng quyền đã được tổ chức cấp.
''')
write('06_Ke_Hoach_Phan_Tich_Va_Quan_Ly_Tai_Lieu.md','Kế hoạch phân tích tiếp theo và kiểm soát chất lượng hồ sơ',r'''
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
''')
# Field inventory: reproduce observations from originals, without copying actual PII values.
previous=(ROOT/'docs/brd-b2b-ev/tools/build_documents.py').read_text()
meaning={}
for node in ast.parse(previous).body:
 if isinstance(node,ast.Assign) and any(isinstance(t,ast.Name) and t.id=='meaning' for t in node.targets):meaning=ast.literal_eval(node.value)
sourcefields=[];rawfields=[];objectfields=[];manifest=[];profiling=[];rawdata={};datakeys={}
for folder in ['datauat','telemetry_sample (2)']:
 base=DOWN/folder
 for p in sorted(base.rglob('*')):
  if not p.is_file() or p.suffix not in ['.json','.jsonl']:continue
  rel=folder+'/'+str(p.relative_to(base));digest=hashlib.sha256(p.read_bytes()).hexdigest()
  if p.suffix=='.jsonl':
   count=0
   def recordraw(typ,obj,path='payload'):
    for key,val in obj.items():
     field=path+'.'+key; entry=rawdata.setdefault((typ,field),{'types':set(),'nulls':0,'count':0,'src':rel})
     entry['types'].add(type(val).__name__);entry['count']+=1;entry['nulls']+=val is None
     if isinstance(val,dict):recordraw(typ,val,field)
     elif isinstance(val,list):
      for sub in val:
       if isinstance(sub,dict):recordraw(typ,sub,field+'[]')
   for line in p.open():
    row=json.loads(line);count+=1;typ=row['message_type'];recordraw(typ,{'message_type':row['message_type'],'received_at':row['received_at']},'envelope');recordraw(typ,row['payload'])
   manifest.append([rel,count,digest]);continue
  data=json.loads(p.read_text());manifest.append([rel,len(data) if isinstance(data,list) else 'object',digest])
  if not isinstance(data,list):
   observed={}
   def walkmetadata(obj,path=''):
    if isinstance(obj,dict):
     for key,val in obj.items():
      field=path+'.'+key if path else key
      entry=observed.setdefault(field,{'types':set(),'count':0,'null':0})
      entry['types'].add(type(val).__name__);entry['count']+=1;entry['null']+=val is None
      if isinstance(val,dict):walkmetadata(val,field)
      elif isinstance(val,list):
       for item in val:
        if isinstance(item,dict):walkmetadata(item,field+'[]')
   walkmetadata(data)
   for field,entry in sorted(observed.items()):objectfields.append([rel,field,','.join(sorted(entry['types'])),entry['null'],entry['count'],'QS cấu trúc metadata/ground truth; không là quy tắc nghiệp vụ','Cần xác nhận','',''])
   continue
  entity=p.stem.replace('b2b_portal_','');keys=sorted(set().union(*(r.keys() for r in data)));datakeys[rel]=keys
  for k in keys:
   vals=[r.get(k) for r in data];non=[v for v in vals if v is not None];nulls=len(vals)-len(non);types=','.join(sorted({type(v).__name__ for v in non})) or 'Chưa suy được: toàn NULL'
   enum=''
   if any(x in k for x in ['status','state','mode','quality','role','country_code','product_type','source_tag']):
    unique=sorted({str(v) for v in non});enum=', '.join(unique) if len(unique)<=25 else f'{len(unique)} giá trị quan sát'
   pii=any(x in k for x in ['name','email','phone','driver_display','photo','_lat','_lng','polyline'])
   sourcefields.append([rel,entity,k,types,f'{nulls}/{len(data)}',enum or 'Chưa có/không liệt kê',meaning.get(k,'Cần chủ dữ liệu giải thích; chưa suy nghĩa từ tên'), 'TK: giải thích nguồn/tên field; chưa xác nhận nghiệp vụ','Chưa xác định','Cần xác nhận','Cần xác nhận','Chưa có','Sàng lọc PII/vị trí' if pii else 'Chưa phân loại chính thức','','',''])
  profiling.append([rel,len(data),len(keys),'QS từ file; không là quy mô production'])
for (typ,field),info in sorted(rawdata.items()):
 key=field.split('.')[-1];scale='Chưa xác nhận';unit='Chưa xác nhận'
 if key in ['soc','soh']:scale='Sample chia 10';unit='%'
 elif key in ['total_voltage','charger_voltage']:scale='Sample chia 10';unit='V'
 elif key in ['total_current','charger_current']:scale='Sample chia 10';unit='A; dấu theo generator, cần protocol thật'
 elif key in ['min_cell_temp','max_cell_temp','charger_temp','mcu_temp','motor_temp']:scale='Sample chia 10';unit='°C'
 elif key=='vehicle_speed':scale='Sample chia 10';unit='km/h'
 elif key in ['vehicle_odo','vehicle_trip']:scale='Sample chia 10';unit='km'
 elif key in ['min_cell_voltage','max_cell_voltage']:scale='Sample giữ nguyên';unit='mV'
 elif key=='timestamp':scale='Sample epoch giây';unit='UTC Instant; ngày nghiệp vụ cần xác nhận'
 elif key in ['latitude','longitude']:scale='Sample giữ nguyên';unit='độ thập phân'
 elif key=='imei' or key=='vin':scale='Giữ chuỗi định danh';unit='Định danh, không tính toán'
 elif field.startswith('envelope'):scale='Không áp scale';unit='Loại bản tin/thời điểm nhận'
 rawfields.append([info['src'],typ,field,','.join(sorted(info['types'])),info['nulls'],info['count'],scale,unit,'QS cấu trúc; TK scale generator, chưa xác nhận nguồn thật','Chưa xác định','Cần xác nhận','','',''])
# Parse complete column declarations of the eight identity/authz tables chosen for this survey.
def parenthesized(text,start):
 level=0;quote=False;i=start
 while i<len(text):
  ch=text[i]
  if ch=="'":
   if quote and i+1<len(text) and text[i+1]=="'":i+=2;continue
   quote=not quote
  elif not quote:
   if ch=='(':level+=1
   elif ch==')':
    level-=1
    if level==0:return text[start+1:i]
  i+=1
 raise ValueError('Unclosed SQL table')
def split_sql(body):
 result=[];level=0;quote=False;i=0;start=0
 while i<len(body):
  ch=body[i]
  if ch=="'":
   if quote and i+1<len(body) and body[i+1]=="'":i+=2;continue
   quote=not quote
  elif not quote:
   if ch in '([':level+=1
   elif ch in ')]':level-=1
   elif ch==',' and level==0:result.append(body[start:i]);start=i+1
  i+=1
 result.append(body[start:]);return result
sql=(ROOT/'src/main/resources/db/migration/V1__source_schemas.sql').read_text()
idpfields=[];idpconstraints=[]
for entity in ['identity.user_account','identity.organization','identity.tenant','identity.user_membership','authz.app_role','authz.permission','authz.user_role_assignment','authz.user_permission_grant']:
 tab=entity.split('.')[1];mt=re.search(r'create table\s+'+tab+r'\s*\(',sql,re.I);body=parenthesized(sql,sql.index('(',mt.start()))
 for part in split_sql(body):
  text=' '.join(part.split());m=re.match(r'([a-z_][a-z_0-9]*)\s+(.+)',text,re.I)
  if not m:continue
  name,definition=m.groups()
  if name.lower() in ['constraint','primary','foreign','unique','check','exclude']:
   idpconstraints.append([entity,text,'QS DDL V1; chưa xác nhận schema đang chạy']);continue
  dtype=re.split(r'\s+(?:default|not\s+null|constraint|primary\s+key|references|unique|check)\b',definition,1,flags=re.I)[0]
  null='Không theo DDL V1' if re.search(r'\bnot null\b|\bprimary key\b',definition,re.I) else 'Có theo khai báo cột; xem CHECK cấp bảng'
  desc=meaning.get(name,'Cần đầu mối IDP/data owner xác nhận ý nghĩa nghiệp vụ')
  idpfields.append([entity,name,dtype,null,definition,desc,'SRC-04; V1__source_schemas.sql','QS DDL tham khảo, không là schema TO-BE','Chưa xác định','Chưa xác nhận','','',''])
# API fields are optional technical references, never requirements.
apifields=[]
with (ROOT/'docs/brd-b2b-ev/v1.1-do-an/data_dictionary_mvp.csv').open(encoding='utf-8-sig') as f:
 for row in csv.DictReader(f):
  if row['Nhóm'].startswith(('identity.','authz.')):continue
  apifields.append([row['Nhóm'],row['Field'],row['Kiểu'],row['Định nghĩa/quy tắc'],row['Nguồn'],'TK contract project; chưa chọn cho dự án mới','Chưa xác nhận','',''])
# Produce a separate complete appendix, not hundreds of field rows in the main BRD narrative.
source_headers=['Nguồn file','Thực thể','Field','Kiểu JSON quan sát','NULL quan sát','Enum quan sát','Giải thích gợi ý','Mức bằng chứng','Data owner','Mục đích nghiệp vụ','Quyền sử dụng','Xác nhận nghiệp vụ','Sàng lọc nhạy cảm','Định nghĩa đã xác nhận','Người/ngày xác nhận','Biên bản']
raw_headers=['File','Message type','Field path','Kiểu JSON','NULL lượt xuất hiện','Lượt xuất hiện','Scale sample','Đơn vị gợi ý','Mức bằng chứng','Data owner','Định nghĩa nghiệp vụ','Quyền/nhạy cảm','Người/ngày xác nhận','Biên bản']
idp_headers=['Thực thể','Cột','Kiểu DDL V1','Nullable DDL','Khai báo cột V1','Giải thích gợi ý','Nguồn','Trạng thái','Data owner','Định nghĩa nghiệp vụ','Quyền sử dụng','Người/ngày xác nhận','Biên bản']
appendix='# Phụ lục kiểm kê trường dữ liệu — bản khảo sát 1.2\n\nDanh mục theo nguồn đã có, chưa phải mô hình dữ liệu được duyệt. Bản Excel có cùng thông tin để BA bổ sung xác nhận.\n\n'
appendix+='## A. Toàn bộ field mảng JSON trong nguồn chỉ định\n\n'+table(source_headers,sourcefields)
appendix+='\n## B. Bản tin raw và đường dẫn field lồng nhau\n\n'+table(raw_headers,rawfields)
appendix+='\n## B2. Field metadata JSON object (edge cases và thông tin bộ mẫu)\n\n'+table(['File','Field path','Kiểu JSON','NULL','Lượt','Bằng chứng','Định nghĩa nghiệp vụ','Owner','Biên bản'],objectfields)
appendix+='\n## C. Toàn bộ cột trong tám bảng identity/authz chọn khảo sát (DDL V1)\n\n'+table(idp_headers,idpfields)
appendix+='\n## D. Ràng buộc cấp bảng liên quan\n\n'+table(['Thực thể','Ràng buộc','Bằng chứng'],idpconstraints)
(OUT/'Phu_Luc_Kiem_Ke_Truong_Du_Lieu.md').write_text(appendix)
# Status/decision registers and traceability are interview artifacts, not UAT.
traces=[[n[0],n[1],n[3],n[5],'Chưa xác nhận nghiệp vụ','',''] for n in needs]
# Add computed inventory scope to the data profile, leaving business interpretation open.
name,title,text=next(x for x in DOCS if x[0]=='02_Nguon_Va_Ho_So_Du_Lieu.md')
text+='\n## 7. Kết quả kiểm kê của lần biên soạn\n\n'+table(['Phạm vi','Số mục','Ý nghĩa'],[['Field JSON mảng',len(sourcefields),'Mọi key quan sát trong JSON nguồn, kể cả ground truth'],['Field metadata JSON object',len(objectfields),'Field path trong edge_cases.json, không phải giao dịch xe'],['Field raw theo message/path',len(rawfields),'Có envelope và field trong points[]; không đếm mỗi điểm là một field'],['Cột identity/authz DDL',len(idpfields),'Đủ cột khai báo của tám bảng đã chọn, không phải toàn hệ thống IDP'],['Field API tham khảo',len(apifields),'Ngữ cảnh contract; không chọn làm yêu cầu dự án mới']])+'\n'+table(['File','Số dòng','Số field','Giới hạn'],profiling)
(OUT/name).write_text(text);DOCS=[(n,t,text if n==name else content) for n,t,content in DOCS]
for p in [DOWN/'BRD_Tham_Khao_Fleetio_Tieng_Viet.pdf',DOWN/'telemetry_sample (2)/README.md',DOWN/'telemetry_sample (2)/generate_telemetry.py',ROOT/'src/main/resources/db/migration/V1__source_schemas.sql',ROOT/'src/main/java/com/company/report/access/adapter/out/PostgresScopeGrantReader.java',ROOT/'src/main/java/com/company/report/access/adapter/out/PostgresPermissionGrantReader.java',ROOT/'src/main/java/com/company/report/access/application/usecase/PermissionChecker.java']:
 manifest.append([str(p),'Tài liệu/mã tham khảo',hashlib.sha256(p.read_bytes()).hexdigest()])
(OUT/'source_manifest.json').write_text(json.dumps({'version':'1.2','stage':'discovery','files':manifest},ensure_ascii=False,indent=2))
def excel_col(n):
 s=''
 while n:n,r=divmod(n-1,26);s=chr(65+r)+s
 return s
sheets=[
('Huong_dan',[['Nội dung','Hướng dẫn'],['Giai đoạn','Khảo sát BA, chưa chốt yêu cầu/giải pháp/UAT'],['Nguồn role','PDF Fleetio BRD-17/mục 5, theo chỉ dẫn người yêu cầu'],['Mức độ','QS quan sát nguồn; TK tham khảo; GT giả thuyết; XN cần người/ngày/biên bản'],['Cách điền','Bổ sung owner, định nghĩa nghiệp vụ, quyền sử dụng và xác nhận sau phỏng vấn'],['Dữ liệu cá nhân','Không có giá trị PII/token trong workbook; cột gợi ý không thay chính sách chính thức'],['Baseline','Không dùng Must/MVP hoặc bốn role đề xuất bản 1.1 cho dự án mới']]),
('Truong_JSON',[source_headers]+sourcefields),
('Truong_Raw',[raw_headers]+rawfields),
('Truong_IDP',[idp_headers]+idpfields),
('Role_Tham_Khao',[['ID BA','Vai trò','Trách nhiệm gợi ý','Nguồn','Tình trạng']]+role_refs),
('Quyen_Can_Khao_Sat',[['ID BA','Chủ đề','Hành động','Phạm vi cần hỏi','Nguồn','Câu hỏi']]+permission_drafts),
('Ma_Tran_Lam_Viec',[['Hành động','Admin','Fleet Manager','Driver','Technician','Trạng thái']]+role_matrix),
('Nhu_Cau_Ung_Vien',[['Mã','Chủ đề','Phát biểu ứng viên','Cơ sở','Khoảng trống','Câu hỏi']]+needs),
('Cau_Hoi',[['ID','Đầu mối cần tìm','Câu hỏi','Bằng chứng cần nhận','Trạng thái','Người trả lời','Ngày','Biên bản','Kết luận']]+questions),
('Van_De_Quyet_Dinh',[['ID','Chủ đề','Điều cần quyết định','Câu hỏi','Trạng thái','Người quyết định','Ngày','Kết luận/biên bản']]+issues),
('Truy_Vet',[['Nhu cầu','Chủ đề','Nguồn gợi ý','Câu hỏi','Trạng thái','Biên bản xác minh','Quyết định']]+traces),
('Nguon',[['ID','Nguồn','Vị trí','Thông tin khai thác','Giới hạn']]+source_defs),
('API_Tham_Khao',[['Ngữ cảnh','Field','Kiểu tham khảo','Giải thích trong source','Nguồn','Giới hạn','Trạng thái','Owner','Biên bản']]+apifields),
('Profile_File',[['File','Số dòng','Số field','Giới hạn']]+profiling),
('Rang_Buoc_DDL',[['Thực thể','Ràng buộc cấp bảng','Bằng chứng']]+idpconstraints),
('Metadata_JSON_Object',[['File','Field path','Kiểu JSON','NULL','Lượt','Bằng chứng','Định nghĩa nghiệp vụ','Owner','Biên bản']]+objectfields)
]
CT='http://schemas.openxmlformats.org/package/2006/content-types';SS='http://schemas.openxmlformats.org/spreadsheetml/2006/main';REL='http://schemas.openxmlformats.org/officeDocument/2006/relationships'
with zipfile.ZipFile(OUT/'Ho_So_Khao_Sat_Du_Lieu_IDP.xlsx','w',zipfile.ZIP_DEFLATED) as z:
 z.writestr('[Content_Types].xml',f'<Types xmlns="{CT}"><Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/><Default Extension="xml" ContentType="application/xml"/><Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>'+''.join(f'<Override PartName="/xl/worksheets/sheet{i}.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>' for i in range(1,len(sheets)+1))+'</Types>')
 z.writestr('_rels/.rels',f'<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="{REL}/officeDocument" Target="xl/workbook.xml"/></Relationships>')
 z.writestr('xl/workbook.xml',f'<workbook xmlns="{SS}" xmlns:r="{REL}"><sheets>'+''.join(f'<sheet name="{escape(name)}" sheetId="{i}" r:id="rId{i}"/>' for i,(name,rows) in enumerate(sheets,1))+'</sheets></workbook>')
 z.writestr('xl/_rels/workbook.xml.rels','<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">'+''.join(f'<Relationship Id="rId{i}" Type="{REL}/worksheet" Target="worksheets/sheet{i}.xml"/>' for i in range(1,len(sheets)+1))+'</Relationships>')
 for i,(name,rows) in enumerate(sheets,1):
  xml=f'<worksheet xmlns="{SS}"><sheetViews><sheetView workbookViewId="0"><pane ySplit="1" topLeftCell="A2" activePane="bottomLeft" state="frozen"/></sheetView></sheetViews><cols>'+''.join(f'<col min="{j}" max="{j}" width="{25 if j<3 else 46}" customWidth="1"/>' for j in range(1,len(rows[0])+1))+'</cols><sheetData>'
  for rn,row in enumerate(rows,1):xml+=f'<row r="{rn}">'+''.join(f'<c r="{excel_col(cn)}{rn}" t="inlineStr"><is><t xml:space="preserve">{escape(str(value))}</t></is></c>' for cn,value in enumerate(row,1))+'</row>'
  xml+='</sheetData>'+f'<autoFilter ref="A1:{excel_col(len(rows[0]))}{len(rows)}"/></worksheet>';z.writestr(f'xl/worksheets/sheet{i}.xml',xml)
# Minimal markdown renderer preserving headings, tables and diagrams as readable code.
def blocks(text):
 lines=text.splitlines();i=0
 while i<len(lines):
  line=lines[i]
  if line.startswith('```'):
   language=line[3:];i+=1;b=[]
   while i<len(lines) and not lines[i].startswith('```'):b.append(lines[i]);i+=1
   yield ('code',language+'\n'+'\n'.join(b));i+=1;continue
  if line.startswith('|'):
   rows=[]
   while i<len(lines) and lines[i].startswith('|'):
    cells=[s.strip().replace('`','') for s in lines[i].strip().strip('|').split('|')]
    if not all(re.fullmatch(r'[:\- ]+',s) for s in cells):rows.append(cells)
    i+=1
   yield ('table',rows);continue
  if line.strip():
   m=re.match(r'^(#{1,6}) (.*)',line)
   yield ('h'+str(len(m[1])),m[2]) if m else ('p',line.replace('`',''))
  i+=1
htmlparts=[];wordparts=[]
W='http://schemas.openxmlformats.org/wordprocessingml/2006/main'
def wp(t,style=None,size=None):
 prop=f'<w:pPr><w:pStyle w:val="{style}"/></w:pPr>' if style else ''
 rp=f'<w:rPr><w:sz w:val="{size}"/></w:rPr>' if size else ''
 return '<w:p>'+prop+'<w:r>'+rp+'<w:t xml:space="preserve">'+escape(t)+'</w:t></w:r></w:p>'
for idx,(name,title,text) in enumerate(DOCS):
 htmlparts.append(f'<article id="doc{idx}">')
 if idx:wordparts.append('<w:p><w:r><w:br w:type="page"/></w:r></w:p>')
 for kind,val in blocks(text):
  if kind=='table':
   htmlparts.append('<div class="table"><table>');wx='<w:tbl><w:tblPr><w:tblW w:w="0" w:type="auto"/><w:tblBorders>'+''.join(f'<w:{side} w:val="single" w:sz="4" w:color="CBD5E1"/>' for side in ['top','left','bottom','right','insideH','insideV'])+'</w:tblBorders></w:tblPr>'
   for rn,row in enumerate(val):
    htmlparts.append('<tr>'+''.join(f'<{"th" if rn==0 else "td"}>{html.escape(cell)}</{"th" if rn==0 else "td"}>' for cell in row)+'</tr>')
    wx+='<w:tr>'+('<w:trPr><w:tblHeader/></w:trPr>' if rn==0 else '')+''.join('<w:tc><w:tcPr><w:tcW w:w="0" w:type="auto"/></w:tcPr>'+wp(cell,size=16 if len(row)>6 else 19)+'</w:tc>' for cell in row)+'</w:tr>'
   htmlparts.append('</table></div>');wordparts.append(wx+'</w:tbl>'+wp(''))
  elif kind=='code':htmlparts.append('<pre>'+html.escape(val)+'</pre>');wordparts.extend(wp(s,'Code',16) for s in val.splitlines())
  else:
   htmlparts.append(f'<{kind}>{html.escape(val)}</{kind}>');wordparts.append(wp(val,'Heading'+kind[1:] if kind.startswith('h') else None))
 htmlparts.append('</article>')
nav=''.join(f'<li><a href="#doc{i}">{html.escape(title)}</a></li>' for i,(_,title,_) in enumerate(DOCS))
(OUT/'BRD_So_Bo_B2B_Xe_Dien.html').write_text('''<!doctype html><html lang="vi"><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>BRD B2B quản lý xe điện</title><style>body{font:16px/1.6 system-ui,sans-serif;color:#173047;background:#f2f5f9;margin:0}main{max-width:1440px;margin:auto;background:white;padding:40px}h1,h2,h3{line-height:1.3;color:#123d60}h1{border-bottom:3px solid #16a085;padding-bottom:16px}article{margin-top:64px}.table{overflow:auto}table{border-collapse:collapse;width:100%;font-size:13px;margin:20px 0}td,th{border:1px solid #cad5df;padding:8px;text-align:left;vertical-align:top;min-width:110px;overflow-wrap:anywhere}th{background:#eaf2f8}pre{background:#edf2f7;overflow:auto;padding:16px;font-size:12px}a{color:#075f8c}@media print{body{background:white}main{padding:0}article{break-before:page}td,th{min-width:0;font-size:8px;padding:4px}h2,h3{break-after:avoid}tr{break-inside:avoid}}@page{size:A4 landscape;margin:15mm}</style><main><h1>BRD sơ bộ B2B quản lý xe điện</h1><p>Phiên bản 1.2 • 22/10/2026 • Khảo sát BA. Dùng Word ghi nhận bối cảnh và nhu cầu ứng viên; dùng Excel xác minh dữ liệu, role, permission và câu hỏi.</p><ol>'''+nav+'</ol>'+''.join(htmlparts)+'</main></html>')
with zipfile.ZipFile(OUT/'BRD_So_Bo_B2B_Xe_Dien.docx','w',zipfile.ZIP_DEFLATED) as z:
 z.writestr('[Content_Types].xml',f'<Types xmlns="{CT}"><Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/><Default Extension="xml" ContentType="application/xml"/><Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/><Override PartName="/word/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.styles+xml"/></Types>')
 z.writestr('_rels/.rels',f'<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="{REL}/officeDocument" Target="word/document.xml"/></Relationships>')
 z.writestr('word/_rels/document.xml.rels',f'<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="{REL}/styles" Target="styles.xml"/></Relationships>')
 styles=f'<w:styles xmlns:w="{W}"><w:docDefaults><w:rPrDefault><w:rPr><w:rFonts w:ascii="Calibri" w:hAnsi="Calibri"/><w:sz w:val="22"/></w:rPr></w:rPrDefault></w:docDefaults><w:style w:type="paragraph" w:default="1" w:styleId="Normal"><w:name w:val="Normal"/></w:style>'
 for lv in range(1,7):styles+=f'<w:style w:type="paragraph" w:styleId="Heading{lv}"><w:name w:val="heading {lv}"/><w:basedOn w:val="Normal"/><w:pPr><w:keepNext/><w:spacing w:before="220" w:after="100"/><w:outlineLvl w:val="{lv-1}"/></w:pPr><w:rPr><w:b/><w:color w:val="123D60"/><w:sz w:val="{34-lv*2}"/></w:rPr></w:style>'
 z.writestr('word/styles.xml',styles+'<w:style w:type="paragraph" w:styleId="Code"><w:name w:val="Code"/><w:rPr><w:rFonts w:ascii="Consolas" w:hAnsi="Consolas"/></w:rPr></w:style></w:styles>')
 front=wp('BỘ TÀI LIỆU BRD','Heading1')+wp('Bối cảnh dự án mới — giai đoạn khảo sát BA','Heading2')+wp('Phiên bản 1.2 | Ngày 22/10/2026 | Thu thập thông tin, chưa phê duyệt nghiệp vụ')+wp('MỤC LỤC','Heading2')+''.join(wp(f'{i+1}. {title}') for i,(_,title,_) in enumerate(DOCS))+wp('Các heading có thể điều hướng trong Navigation Pane của Word. Sơ đồ Mermaid có mã nguồn để hiệu chỉnh; Excel đi kèm dùng rà soát các bảng nhiều cột.')+'<w:p><w:r><w:br w:type="page"/></w:r></w:p>'
 z.writestr('word/document.xml',f'<?xml version="1.0" encoding="UTF-8" standalone="yes"?><w:document xmlns:w="{W}"><w:body>'+front+''.join(wordparts)+'<w:sectPr><w:pgSz w:w="16838" w:h="11906" w:orient="landscape"/><w:pgMar w:top="700" w:right="700" w:bottom="700" w:left="700"/></w:sectPr></w:body></w:document>')
for filename,headers,rows in [('truong_du_lieu_json.csv',source_headers,sourcefields),('metadata_json_object.csv',sheets[-1][1][0],objectfields),('truong_telemetry_raw.csv',raw_headers,rawfields),('truong_idp_ddl.csv',idp_headers,idpfields),('role_tham_khao.csv',sheets[4][1][0],role_refs),('quyen_can_khao_sat.csv',sheets[5][1][0],permission_drafts),('nhu_cau_ung_vien.csv',sheets[7][1][0],needs),('cau_hoi_khao_sat.csv',sheets[8][1][0],questions),('van_de_quyet_dinh.csv',sheets[9][1][0],issues)]:
 with (OUT/filename).open('w',encoding='utf-8-sig',newline='') as f:w=csv.writer(f);w.writerow(headers);w.writerows(rows)
readme=f'''# BRD sơ bộ 1.2 — Hồ sơ khảo sát BA cho dự án mới

Bản hiện hành phục vụ **thu thập và xác minh thông tin**, chưa chốt yêu cầu phát triển. Sáu chủ đề vẫn được giữ làm khung khảo sát: Fleet Overview, Organization/User, Error Report, Action List, Telemetry và IDP.

- [Word BRD sơ bộ](BRD_So_Bo_B2B_Xe_Dien.docx)
- [Excel hồ sơ dữ liệu, IDP và câu hỏi](Ho_So_Khao_Sat_Du_Lieu_IDP.xlsx)
- [HTML đọc nhanh](BRD_So_Bo_B2B_Xe_Dien.html)
- [Gói ZIP đầy đủ](Bo_Tai_Lieu_BRD_So_Bo_v1.2_Khao_Sat.zip)
- [Phụ lục đầy đủ trường dữ liệu](Phu_Luc_Kiem_Ke_Truong_Du_Lieu.md)

## Sáu tài liệu chính

'''+''.join(f'{i+1}. [{title}]({name})\n' for i,(name,title,_) in enumerate(DOCS))+f'''
## Bản này có gì

{len(needs)} nhu cầu ứng viên, {len(questions)} câu hỏi khảo sát, {len(issues)} vấn đề cần quyết định; role tham khảo Admin/Fleet Manager/Driver/Technician theo PDF Fleetio BRD-17 và mục 5. Ma trận quyền làm việc được đánh dấu V?/X?/chưa rõ, không gán thành quyền chính thức.

Kiểm kê {len(sourcefields)} field JSON mảng, {len(objectfields)} field path metadata JSON object, {len(rawfields)} field raw theo message/path, {len(idpfields)} cột DDL của 8 bảng identity/authz, và {len(apifields)} field API tham khảo theo ngữ cảnh. Mỗi nhóm giữ nguồn và giới hạn; số field không phải số chức năng/cột cần xây. Không thêm 206 field nghiệp vụ đề xuất của bản 1.0 vào bản hiện tại.

Excel gồm {len(sheets)} sheet để cập nhật owner, định nghĩa, quyền sử dụng, người xác nhận và biên bản. Những ô thiếu thông tin được giữ trống hoặc chờ xác nhận, không điền giả dữ liệu nghiệp vụ.

## Thay đổi so với 1.1

Bỏ cách tiếp cận bài demo/triển khai đồ án; không dùng 21 yêu cầu bắt buộc, 33 UAT, công nghệ/token demo hoặc vai trò OPERATOR/VIEWER làm baseline cho dự án mới. Các bản cũ vẫn được giữ lịch sử. Chưa có tuyên bố Approved, UAT Passed hoặc chốt giải pháp.

## Sử dụng và cập nhật

Đọc BRD sơ bộ → xem dictionary/IDP → dùng câu hỏi làm việc với stakeholder → điền biên bản và xác nhận → cập nhật nhu cầu/quyết định → sau đó mới lập BRD được duyệt và yêu cầu chi tiết. Những ngưỡng/công thức/quy trình có trong project là bằng chứng tham khảo, không tự thành chính sách của khách hàng.

Công cụ tái sinh: `python3 docs/brd-b2b-ev/v1.2-khao-sat/tools/build_documents.py`. Nội dung chuẩn trong script; dữ liệu JSON/DDL được đọc từ nguồn. Sửa nội dung và câu trả lời trong script hoặc lưu workbook đã điền thành bản riêng trước khi tái sinh để tránh ghi đè. Word giữ sơ đồ nếu có dưới dạng mã; file được kiểm tra cấu trúc ZIP/XML, chưa render bằng Word/Excel thật.
'''
(OUT/'README.md').write_text(readme)
with zipfile.ZipFile(OUT/'Bo_Tai_Lieu_BRD_So_Bo_v1.2_Khao_Sat.zip','w',zipfile.ZIP_DEFLATED) as z:
 for p in sorted(OUT.rglob('*')):
  if p.is_file() and p.suffix!='.zip':z.write(p,p.relative_to(OUT))
print(json.dumps({'documents':len(DOCS),'sheets':len(sheets),'candidate_needs':len(needs),'questions':len(questions),'open_issues':len(issues),'json_fields':len(sourcefields),'raw_fields':len(rawfields),'json_object_paths':len(objectfields),'idp_columns':len(idpfields),'reference_api_fields':len(apifields)},ensure_ascii=False))

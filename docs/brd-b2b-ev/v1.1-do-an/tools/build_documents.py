from pathlib import Path
import csv,json,re,html,zipfile
from xml.sax.saxutils import escape
OUT=Path(__file__).resolve().parents[1]
ROOT=OUT.parents[2]
DOCS=[]
def table(headers,rows):
 return '| '+' | '.join(headers)+' |\n| '+' | '.join(['---']*len(headers))+' |\n'+''.join('| '+' | '.join(str(v).replace('|',' / ').replace('\n',' ') for v in r)+' |\n' for r in rows)
def write(name,title,body):
 text=f'# {title}\n\nPhiên bản 1.1 · Ngày 22/10/2026 · Phạm vi đồ án sinh viên · Dự thảo\n\n'+body.strip()+'\n'
 (OUT/name).write_text(text);DOCS.append((name,title,text))
requirements=[]
def req(code,module,title,actor,pre,flow,rules,expected,source):
 requirements.append([code,module,title,actor,pre,flow,rules,expected,source,'Bắt buộc trong MVP'])
req('FR-FLT-01','Fleet Overview','Xem tổng quan đội xe','Người xem báo cáo','Token hợp lệ; có scope; ngày đã nạp dữ liệu','Chọn ngày/scope → tải số xe theo trạng thái, gán tài xế và active_rate','Tổng xe gồm OPERATIONAL/MAINTENANCE/RETIRED; không cộng cha/con; rate thang 0–1','Tổng trạng thái và assigned+unassigned bằng total; zero denominator trả null','FleetOverviewController; FleetOverviewResponse; docs/data-dictionary-j1.md')
req('FR-FLT-02','Fleet Overview','Xem danh sách xe theo snapshot','Người xem báo cáo','Có snapshot và scope được phép','Từ tổng quan → danh sách xe → lọc trạng thái → trang kế','Giữ ID chính xác; plate/driver có thể null; filter/limit theo API','Đúng xe/ngày/scope; không lặp/bỏ dòng khi dữ liệu ổn định','VehicleListController; VehicleListService')
req('FR-FLT-03','Fleet Overview','Xem biến động và xe chưa gán','Người xem báo cáo','Có dữ liệu D, có hoặc thiếu D−1/D−7','Xem added/removed 1d/7d và unassigned_over_7d','Hiệu tập ID theo scope từng ngày; chưa gán dùng >7, thiếu mốc trả null','Chuyển nội bộ không làm tăng tổng scope cha; số thiếu mốc không bị đổi 0','decision 006/008; FleetDailyRollup')
req('FR-ORG-01','Organization/User','Xem thống kê tổ chức','Người xem báo cáo','Scope bao phủ root của organization','Chọn ngày/scope → xem số tenant/branch/vehicle/driver/user','Số liệu org là toàn tổ chức; scope nhánh không được thấy tổng toàn org; không ép kết quả rỗng thành 0','Thống kê khớp snapshot; org ngoài scope không xuất hiện','OrgOverviewController; OrgOverview domain')
req('FR-ORG-02','Organization/User','Xem danh sách người dùng','Người xem báo cáo','Có snapshot user theo ngày','Chọn scope/ngày → lọc role/never_logged_in → phân trang','Chỉ hiện ID, email_domain, trạng thái, role_codes và thời gian đăng nhập theo response; không tự thêm email đầy đủ','Đúng filter; user ngoài scope không hiện; null thời gian đăng nhập được giữ','UserListController; PostgresUserListQueryAdapter')
req('FR-ORG-03','Organization/User','Hiểu trạng thái sử dụng tài khoản','Quản lý tổ chức','Có dữ liệu nguồn và nhãn hạn chế lịch sử','Xem active/never_logged_in, role và membership của người dùng','account_active khác membership_status; logged_in_7d_count có thể null vì nguồn thiếu last_login; không tự dựng lịch sử','Giao diện/API không đánh đồng null với chưa đăng nhập hoặc 0 ngày','OrgOverview domain; docs/data-dictionary-j1.md')
req('FR-ERR-01','Error Report','Báo cáo request và lỗi theo giờ','Người xem báo cáo','Có fixture ops.request_log đã công bố','Chọn from/to/scope → xem total,error rate,4xx,5xx,timeout và p95','[from,to) tối đa 31 ngày; bucket +07; lỗi gồm TIMEOUT dù HTTP status 0; rate thang 0–100','Số lỗi và denominator đúng scope; p95 từ duration thô, không trung bình percentile','RequestReportController; docs/w5-request-report-query-contract.md')
req('FR-ERR-02','Error Report','Xem nhóm lỗi phổ biến','Người xem báo cáo','Có request lỗi và scope','Lọc component/route → xem Top Errors','Group component/route/category/code; denominator gồm mọi request của component/route; limit 1..100','SUCCESS-only không sinh nhóm lỗi; category/code null theo contract','PostgresRequestReportReader; RequestReportResponse')
req('FR-ERR-03','Error Report','Phân biệt không có lỗi và chưa có log','Người xem báo cáo','Nguồn log có nhãn demo','Chọn kỳ có request thành công, kỳ không có request và thử lỗi DB','Fixture là dữ liệu minh họa; chưa xây collector log production; list rỗng không chứng minh hệ thống vận hành tốt','Kỳ không request trả data rỗng; DB lỗi trả 503; hiển thị nguồn demo rõ','docs/w5-request-report-query-contract.md')
req('FR-ACT-01','Action List','Tra cứu danh sách ca lỗi','Người xem báo cáo','Có case theo scope','Lọc status/severity/component/assignee → sort → phân trang','Page_size 1..200; mặc định nhóm ca mở; actor/quyền do server; case không tenant không lộ ngoài quyền','Trả đúng filter; cursor đổi context/version yêu cầu đọc lại','ActionListController; docs/w5-action-list-query-contract.md')
req('FR-ACT-02','Action List','Nhận và xử lý ca lỗi','Nhân viên xử lý lỗi','Có quyền đọc scope và report:error-case:write phủ tenant thật','Chọn case → ACKNOWLEDGED/IN_PROGRESS → cập nhật assignee/note → RESOLVED/WONT_FIX','Theo ErrorCaseStatus; actor lấy server; không tự PATCH sang NEW/REOPENED hoặc sửa case đóng','Chuyển hợp lệ lưu đúng; chuyển sai 409; thiếu quyền 403','ActionListWriteController; ErrorCaseStatus; PermissionChecker')
req('FR-ACT-03','Action List','Chống gửi lặp và lưu vết xử lý','Nhân viên xử lý lỗi','Có case và UUID Idempotency-Key','PATCH → retry cùng body/key → xem kết quả và audit','Cùng lệnh không thêm tác động; khác body cùng key trả 409; data/audit/ledger atomic; retry kiểm tra quyền lại','Không nhân audit/revision do retry; rollback không ghi dở','docs/w5-action-list-query-contract.md; V20/V24')
req('FR-ACT-04','Action List','Xuất danh sách ca lỗi CSV','Người xem báo cáo','Có quyền đọc scope','Chọn filter → xuất CSV → đối chiếu số dòng','Dùng cùng quyền/filter; cap mặc định 10.000 dòng/8 MiB; không cắt cụt; null thành ô trống','CSV đúng manifest; vượt cap báo lỗi; chuỗi formula được xử lý theo renderer','ActionListCsvController; ActionListCsvRenderer')
req('FR-TEL-01','Telemetry','Xem telemetry tổng hợp theo ngày','Người xem báo cáo','Fleet snapshot là mẫu số; chọn date/scope','Xem total/reporting/silent/missing/reporting_rate/avg SOH/cảnh báo','MVP dùng /telemetry/daily; rate 0–1; reporting đếm row latest hợp quyền kể cả MISSING; không dùng expected sample như cùng định nghĩa','Mẫu số bằng Fleet; total=0 rate null; labels giải thích reporting khác missing','TelemetryReportController; docs/w5-telemetry-query-contract.md')
req('FR-TEL-02','Telemetry','Xem xe và tình trạng dữ liệu','Người xem báo cáo','Có Fleet snapshot, telemetry có thể thiếu','Chọn data_status → xem vehicle ID,VIN,plate,ODO,SOH,nhiệt,silent_hours và trang kế','Latest revision toàn cục trước lọc quyền; latest ngoài scope che metric/revision/lineage, không dùng bản cũ','Không rò dữ liệu chuyển tenant; null không tự thành 0; trạng thái được giữ','TelemetryReportResponse.Vehicle; PostgresTelemetryDayQueryAdapter')
req('FR-TEL-03','Telemetry','Xem cảnh báo và độ mới dữ liệu','Người xem báo cáo','Có dữ liệu pin hoặc giá trị null','Xem count SOH<80,nhiệt>55 và data_as_of/rebuilding','80,0 và 55,0 không vượt; 79,9 và 55,1 có; ngưỡng là demo; latest battery không đủ lịch sử SOH','Count đúng biên; phân biệt generated_at và data_as_of; không tự dựng SOH ngày cũ','TelemetryDay contract; sample README; TelemetryReportResponse')
req('FR-TEL-04','Telemetry','Kiểm chứng một tình huống dữ liệu đến muộn','Sinh viên vận hành demo','Môi trường kiểm thử riêng; fixture 28/09 và correction','Build revision ban đầu → nạp correction qua công cụ có sẵn → rebuild → đọc lại','Pipeline/replay là công cụ chuẩn bị demo; không xây màn hình điều phối job hoặc ingest thiết bị thực','Fixture 28/09 chuyển PARTIAL/4 chuyến sang OK/36km/5 chuyến theo mẫu; API daily đối chiếu theo contract riêng','ground_truth/edge_cases.json; docs/w5-telemetry-query-contract.md')
req('FR-IDP-01','IDP','Nhận diện người gọi bằng tài khoản demo','Người dùng demo','Có user và token cá nhân cấu hình server','Gửi bearer → server map user_account_id → resolve grants → gọi báo cáo','Tái dùng REPORT_API_TOKENS; không xây IdP/Keycloak server/SSO/password mới; thiếu/sai token 401','Caller không thể tự chọn actor/grants bằng query/body; không ghi token vào tài liệu/log','ReportCallerFilter; application.yml')
req('FR-IDP-02','IDP','Quản lý bộ vai trò cố định và scope','Quản trị demo','Có bốn role mẫu và user/tenant tham chiếu hợp lệ','Dùng script/fixture có kiểm soát để gán role,scope_mode và thời hạn; đọc lại kết quả','ADMIN/MANAGER/OPERATOR/VIEWER là đề xuất; tận dụng app_role/user_role_assignment; không làm role designer hay giao diện CRUD IDP','Role/grant không vượt scope được giao; SELF_ONLY và SELF_AND_CHILDREN có demo riêng','PDF BRD-17/mục 5; authz.app_role/user_role_assignment; ĐX script quản trị')
req('FR-IDP-03','IDP','Cấp hoặc thu hồi quyền xử lý lỗi','Quản trị demo','User có role và scope đọc; grant ghi được cấp riêng','Cấp ALLOW write theo scope → thử PATCH → thu hồi hoặc thêm DENY → thử lại','Reader hiện tại đọc user_permission_grant, không tự suy write từ role_code; role OPERATOR không thay thế write grant; DENY thắng ALLOW','Viewer không ghi; Operator có grant ghi được; revoke/DENY chặn request tiếp theo; lưu bằng chứng thay đổi','PostgresPermissionGrantReader; PermissionChecker; PDF nguyên tắc quyền tối thiểu')
req('FR-IDP-04','IDP','Cách ly và chứng minh quyền của từng vai trò','Người dùng demo/QA','Bộ user synthetic, scope cha/con và hai nhánh','Gọi năm nhóm báo cáo và CSV/PATCH bằng các account mẫu','Mọi read route hiện dùng scope grant, chưa có read permission riêng từng module; chọn scope chỉ thu hẹp; kiểm quyền trên API','403 ngoài scope; không dùng ẩn nút làm bảo mật; GLOBAL vẫn chọn scope; lưu ma trận actual','PostgresScopeGrantReader; ScopeAccess; PDF BRD-17')
write('01_BRD_Pham_Vi_Do_An.md','BRD tổng thể — MVP báo cáo và giám sát xe điện',r'''
## 1. Mục tiêu và thay đổi so với 1.0

Đồ án xây dựng một hệ thống báo cáo, giám sát đội xe điện và xử lý lỗi cơ bản trên nền backend sẵn có. Mục tiêu là có phạm vi hoàn thành rõ ràng, dữ liệu demo có thể đối soát và quyền truy cập theo tổ chức. Phiên bản 1.1 thay thế phạm vi triển khai 1.0; bản cũ giữ làm tham khảo mở rộng.

Giới hạn còn sáu nhóm: Fleet Overview, Organization/User, Error Report, Action List, Telemetry và IDP. Đồ án không phải hệ thống tác nghiệp toàn vòng đời xe. Người dùng xem dữ liệu đã nạp; chỉ Action List có thao tác cập nhật nghiệp vụ trong MVP. IDP thực hiện cấu hình danh tính/role/quyền tối thiểu bằng seed/script và API được bảo vệ.

Tên IDP (Identity Provider) trong tài liệu là nhóm nhận diện người dùng và cấu hình quyền cho đồ án. Không xây một nhà cung cấp danh tính mới. Project có keycloak_sub/keycloak_realm trong schema nhưng chưa đủ chứng minh tích hợp đăng nhập Keycloak đang hoạt động; MVP tái dùng bearer token map ở server.

## 2. Phạm vi hoàn thành

| Phân hệ | Bắt buộc trong đồ án | Giới hạn để dễ hoàn thành |
| --- | --- | --- |
| Fleet Overview | KPI xe, trạng thái, phân công hiện tại, biến động 1/7 ngày, danh sách xe | Chỉ đọc snapshot; không tạo/sửa xe hoặc giao xe |
| Organization/User | Tổng quan tổ chức, danh sách user, role và trạng thái đăng nhập/membership | Chỉ đọc báo cáo; không xây CRUD tổ chức/tài khoản |
| Error Report | Lỗi request theo giờ, error rate, p95 và Top Errors | Dùng fixture log; không làm collector production |
| Action List | Danh sách/lọc/sort/paging, cập nhật status/assignee/note có quyền, CSV | Ca lỗi hệ thống; không issue sửa chữa xe/WO |
| Telemetry | Daily, danh sách xe, thiếu dữ liệu, SOH/nhiệt, một demo correction | Không thiết bị thực, GPS map, phiên sạc, trend SOH thiếu nguồn |
| IDP | Token nhận diện; 4 role cố định; scope; ALLOW/DENY cho case write; cấp/thu hồi demo | Seed/script có kiểm soát; không SSO/MFA/password reset hoặc role designer |

## 3. Đối tượng và đầu ra

Sinh viên vừa làm BA, phát triển và kiểm thử. Giảng viên/người hướng dẫn duyệt phạm vi và nhận bằng chứng demo. Tác nhân hệ thống gồm Admin demo, Manager, Operator và Viewer. Dữ liệu identity thiếu được bổ sung bằng fixture synthetic, không gọi đó là dữ liệu người dùng thật.

Đầu ra bắt buộc: backend chạy được, PostgreSQL có dữ liệu đã nạp, bộ cấu hình tài khoản/quyền demo, báo cáo có thể xem bằng Grafana và/hoặc API client, Action List PATCH/CSV qua API, tài liệu trường dữ liệu và bộ UAT có expected/actual. Giữ Grafana hiện có; không bắt buộc xây frontend riêng. Nếu có giao diện, dùng cùng API và quyền; không tạo hai bộ tính KPI.

## 4. Tiêu chí hoàn thành

Sáu nhóm chức năng đều có dữ liệu và kịch bản demo; yêu cầu bắt buộc trong tài liệu 02 có UAT đạt hoặc ngoại lệ được giảng viên chấp nhận. Kiểm tra tổng Fleet/Telemetry, tách null và 0, quyền hai nhánh/SELF_ONLY, cập nhật case đúng quyền, retry và correction. Nộp được hướng dẫn chạy/reset fixture trong DB riêng, ảnh hoặc response và bảng kết quả UAT.

Không đặt mục tiêu doanh nghiệp như SLA 99,5%, xử lý hàng triệu xe, RPO/RTO hoặc tiết kiệm chi phí. Chỉ đo thời gian đáp ứng trên máy demo và ghi cấu hình thật. Bộ dữ liệu 168 xe là phạm vi chứng minh đồ án, không là cam kết năng lực sản phẩm.

## 5. Nguyên tắc và nhãn bằng chứng

HT=có mã/contract hiện tại, không mặc định đã chạy đạt; DL=có dữ liệu/schema; ĐX=thiết kế cần bổ sung. IDP vai trò nghiệp vụ là ĐX dựa vào PDF; cơ chế token/scope/write grant là HT trong project. Bộ UAT là thiết kế, chưa được thực thi khi biên soạn BRD.

Mọi ngày nghiệp vụ dùng Asia/Ho_Chi_Minh. Filter scope không cấp quyền. Dữ liệu UAT được đọc từ file, không can thiệp hệ thống thật. CSV chỉ xuất Action List vì đã có chức năng. Các tiện ích cache/MV/backfill có thể tái dùng nhưng không trở thành hạng mục bắt buộc phải phát triển mới.

## 6. Hướng mở rộng sau đồ án

Sau khi MVP hoàn tất mới cân nhắc: frontend riêng; SSO/Keycloak và màn quản trị IDP; phân quyền xem từng module; collector log thật; trend pin có lịch sử; CRUD xe/driver/phân công; bảo trì/sạc/chi phí/kho/mobile. Đây chỉ là danh sách ý tưởng, không có requirement hay UAT bắt buộc trong 1.1. Khi bổ sung, tạo phiên bản BRD mới với nguồn dữ liệu và tiêu chí riêng.
''')
parts=['## 1. Cách đọc\n\nCác yêu cầu dưới đây đều bắt buộc trong MVP. “Bắt buộc” không đồng nghĩa phải viết lại phần đã có: ưu tiên chạy, đối soát và chứng minh bằng demo. Mọi thao tác quản trị IDP có thể thực hiện bằng seed/script có kiểm soát, không yêu cầu thêm màn hình.']
for r in requirements:
 code,module,title,actor,pre,flow,rules,expected,source,priority=r
 parts.append(f'## {code} — {title}\n\n'+table(['Nội dung','Đặc tả'],[['Phân hệ',module],['Tác nhân',actor],['Tiền điều kiện',pre],['Luồng chính',flow],['Quy tắc/ngoại lệ',rules],['Kết quả chấp nhận',expected],['Nguồn/bằng chứng',source]]))
write('02_Yeu_Cau_Chuc_Nang.md','Yêu cầu chức năng MVP sáu phân hệ','\n\n'.join(parts))
roles=[['ADMIN','Quản trị bộ dữ liệu demo; xem 5 nhóm báo cáo','GLOBAL hoặc phạm vi demo được giao','Chỉ ghi case nếu có ALLOW write riêng','Chuẩn bị/cấp/thu hồi bằng script/fixture có kiểm soát'],['MANAGER','Xem Fleet, Org/User, Error Report, Action List, Telemetry','SELF_AND_CHILDREN tại node quản lý','Không mặc định','Không'],['OPERATOR','Xem 5 nhóm báo cáo và xử lý case khi được cấp quyền','SELF_ONLY hoặc SELF_AND_CHILDREN tại đơn vị','Có khi ALLOW write phủ tenant thật và không DENY','Không'],['VIEWER','Xem 5 nhóm báo cáo và CSV Action List theo scope','SELF_ONLY hoặc SELF_AND_CHILDREN được cấp','Không','Không']]
permissions=[['READ_SCOPE','Quyền đọc chung 5 nhóm báo cáo','HT: user_role_assignment + scope_mode, không phải permission_code mới','Mọi role active có scope hợp lệ đều đọc được; không tạo ma trận read riêng từng module'],['report:error-case:write','Cập nhật status/assignee/note case','HT: authz.permission/user_permission_grant và PermissionChecker','Cần cả read scope và ALLOW write; DENY ưu tiên; tên role không tự cấp quyền'],['ADMIN_DEMO','Thực hiện quy trình quản trị fixture','ĐX: quy trình/script của người vận hành demo, không phải API permission mới','Không công khai qua browser; không mặc định cấp DB credential cho user ADMIN']]
write('03_IDP_Role_Permission_Va_Quy_Tac.md','IDP tối giản, role, permission và quy tắc nghiệp vụ',r'''
## 1. Phần tham khảo Fleetio và cách áp dụng

PDF BRD_Tham_Khao_Fleetio_Tieng_Viet.pdf, BRD-17 “Người dùng, vai trò & bảo mật”, nêu User/Role/Permission, cấu hình tổ chức, quyền tối thiểu và giới hạn phạm vi. Mục 5 có ma trận Admin/Fleet manager/Driver/Technician và nhấn mạnh đó là đề xuất. Bộ BRD đồ án áp dụng cấu trúc user→role→hành động→scope; không sao chép các quyền kiểm tra/bảo trì/chi phí vì đã ngoài phạm vi.

ADMIN gần Admin; MANAGER gần Fleet manager. OPERATOR và VIEWER là vai trò đề xuất riêng cho báo cáo/xử lý lỗi của đồ án; không khẳng định Fleetio có hai role này. Không đưa Driver/Technician vào MVP vì không làm tác nghiệp tài xế/xưởng. PDF là tài liệu tham khảo công khai, không mô tả dữ liệu hay cơ chế IDP thực tế của project.

## 2. Chức năng IDP phải hoàn thành

Dùng danh tính demo hiện có hoặc synthetic; token cá nhân ánh xạ server sang user_account_id. Tạo danh mục bốn role; gán role, scope và thời hạn bằng script/fixture. Cấp/thu hồi grant ghi ca lỗi bằng công cụ quản trị có kiểm soát, có bản ghi actor/thời điểm/lý do trong audit nếu công cụ hỗ trợ hoặc nhật ký quản trị demo kèm before/after và ID thay đổi. Chứng minh quyền có hiệu lực qua request thực tế. Không làm CRUD user, thiết kế role tùy biến hay màn quản trị IDP trong MVP.

Không lưu mật khẩu/token thật trong BRD/CSV. Khi cần đăng nhập để trình diễn, dùng API client chọn profile credential cá nhân đã cấu hình; không gọi đó là hoàn thành giao thức SSO. Nếu xây frontend riêng sau này mới xác định login/session tương ứng.

## 3. Bốn vai trò đề xuất

'''+table(['Role code','Nhiệm vụ','Scope mẫu','Ghi Action List','Quản trị IDP'],roles)+r'''

Tên role chỉ là nhóm nghiệp vụ. Adapter hiện tại xem mọi role assignment còn hiệu lực như grant đọc scope. Vì vậy tất cả bốn role đều được đọc năm nhóm báo cáo trong scope; sự khác nhau chính là phạm vi và grant ghi ca lỗi. Không mô tả VIEWER bị chặn Error Report nếu backend chưa có kiểm tra read permission tương ứng.

## 4. Danh mục quyền tối thiểu

'''+table(['Quyền/khái niệm','Tác dụng','Cơ chế','Điều kiện'],permissions)+r'''

### 4.1. Ma trận thao tác

| Chức năng | ADMIN | MANAGER | OPERATOR | VIEWER |
| --- | --- | --- | --- | --- |
| Fleet Overview và danh sách xe | Xem theo scope | Xem theo scope | Xem theo scope | Xem theo scope |
| Organization/User | Xem khi scope phủ root org/user tương ứng | Như ADMIN trong scope | Như ADMIN trong scope | Như ADMIN trong scope |
| Error Report | Xem theo scope | Xem theo scope | Xem theo scope | Xem theo scope |
| Telemetry | Xem theo scope | Xem theo scope | Xem theo scope | Xem theo scope |
| Action List/CSV | Xem/xuất theo scope | Xem/xuất theo scope | Xem/xuất theo scope | Xem/xuất theo scope |
| PATCH Action List | Chỉ khi có grant write | Không mặc định | Có grant write mới thực hiện | Không |
| Cấu hình role/grant demo | Theo quy trình quản trị, không là endpoint công khai | Không | Không | Không |

### 4.2. Quy tắc hiệu lực và thu hồi

Read grant dùng active=true, revoked_at null, effective_from<=now và effective_until null hoặc >now. Khoảng kết thúc là loại trừ. Write grant hiện tại dùng active/revoked_at, country và scope_tenant_path; không có trường effective_until trong bảng user_permission_grant. Khi quyền role hết hạn, read scope không hợp lệ thì PATCH cũng bị chặn dù write grant còn; vẫn cần thu hồi grant ghi không còn dùng để giữ cấu hình rõ ràng.

Thu hồi role phải cập nhật active/revoked_at/revoked_by nhất quán ràng buộc DB. Thu hồi write phải cập nhật active/revoked_at; không xóa lịch sử. Đổi role OPERATOR→VIEWER không tự thu hồi direct grant trong mã hiện tại: quy trình quản trị demo phải thu hồi write không còn phù hợp và kiểm tra lại. Nếu user còn role khác đủ điều kiện, đối chiếu toàn bộ assignment/grant trước quyết định, không xóa nhầm quyền từ nguồn khác.

Read scope phải hợp lệ và permission write phải phủ tenant thật của case. SELF_ONLY không ghi case con dù direct write grant phủ subtree. DENY write thắng ALLOW trong cùng country/scope; đây không phải DENY cho mọi thao tác đọc. Không tự mở rộng cơ chế hiện có thành một policy engine phức tạp.

Khóa tài khoản ở identity.user_account.active chưa được ReportCallerFilter kiểm tra trực tiếp. Do đó không cam kết active=false tự chặn bearer. MVP demo thu hồi quyền bằng revoke assignment/grant; khi cần vô hiệu hoàn toàn credential, bỏ token khỏi cấu hình server và nạp lại cấu hình theo cách app hỗ trợ. Kiểm tra trạng thái account ở filter là hướng mở rộng, chưa là yêu cầu mới.

## 5. Bộ dữ liệu IDP demo nhỏ

Dùng cây đã có trong DB; có thể chọn vn.xanh_ha_noi và hai nhánh con từ seed V13/V15. Không tự trộn path này với vn.fefefe trong UAT nếu chưa có mapping. User demo có ID synthetic, không dùng tên/email của tài xế UAT.

| Tài khoản ký hiệu | Role | Scope / quyền cần chứng minh |
| --- | --- | --- |
| demo_admin | ADMIN | GLOBAL trên root vn; chỉ dùng bộ demo; grant ghi nếu bài demo cần |
| demo_manager | MANAGER | SELF_AND_CHILDREN trên một node có nhánh con |
| demo_operator | OPERATOR | SELF_AND_CHILDREN tại nhánh A; ALLOW report:error-case:write cùng nhánh |
| demo_viewer | VIEWER | Cùng nhánh A, không grant write; kết quả đọc dùng để so với operator |
| demo_self | VIEWER | SELF_ONLY tại node có cả xe trực tiếp và xe con; chứng minh không lộ con |

Đây là danh sách fixture cần chuẩn bị, không phải account đã tạo bởi việc viết BRD. Seed user_account phải đáp ứng DDL hiện có: username lower-case, keycloak_sub/realm placeholder synthetic duy nhất, email synthetic hoặc phone giả hợp lệ theo schema; không tạo credential IdP thật. Seed organization/tenant trước membership/role assignment. permission_code write phải có trước direct grant. Không gán GLOBAL cho mọi user để “demo cho chạy”.

## 6. Luồng quản trị tối thiểu

IDP-F01 Cấp quyền: quản trị viên chọn user/role/scope → kiểm tra tham chiếu → ghi assignment hiệu lực → cấp direct write nếu user được xử lý lỗi → lưu nhật ký trước/sau → dùng token của user gọi read/PATCH để kiểm chứng.

IDP-F02 Thu hồi: chọn assignment/grant đúng ID → ghi actor/thời gian/lý do → revoke nhất quán → gọi lại read hoặc PATCH → kiểm tra 403 theo quyền còn lại. Không lấy việc ẩn nút UI làm bằng chứng thu hồi.

IDP-F03 Thử DENY: user có read scope và write ALLOW → thêm write DENY vào nhánh A → PATCH nhánh A bị 403 → xóa hiệu lực DENY bằng revoke trên bộ test → kiểm tra kết quả quyền phục hồi theo grant còn lại. DENY không làm mất read grant.

## 7. Quy tắc dùng chung sáu phân hệ

| Mã | Quy tắc bắt buộc |
| --- | --- |
| BR-01 | Ngày D là +07, [D 00:00,D+1 00:00). Request report nhận Instant có timezone |
| BR-02 | NULL khác 0; lỗi DB khác không có bản ghi; không lấp dữ liệu thiếu bằng số 0 |
| BR-03 | Fleet total gồm 3 status và bằng assigned+unassigned; không cộng cha với con |
| BR-04 | active_rate và telemetry daily reporting_rate dùng 0–1; Error Report error_rate_pct dùng 0–100 |
| BR-05 | unassigned_over_7d đếm >7; added/removed thiếu mốc thì null |
| BR-06 | ID BIGINT có thể vượt 2^53−1; giữ nguyên khi đọc bằng JS/Excel, không đổi API number sang string âm thầm |
| BR-07 | Org Overview là tổng org; chỉ caller phủ root org được thấy, không trả tổng org cho user chỉ có nhánh |
| BR-08 | Telemetry latest ngoài scope không fallback revision cũ; MISSING/silent/reporting có định nghĩa riêng |
| BR-09 | Query filter không mở quyền; server xác định caller, actor và scope; CSV cùng chính sách đọc |
| BR-10 | Case severity P1/P2/P3; status NEW/ACKNOWLEDGED/IN_PROGRESS/RESOLVED/WONT_FIX/REOPENED |
| BR-11 | Trong case mở: cho IN_PROGRESS hoặc trạng thái đóng; ACKNOWLEDGED khi hiện tại khác IN_PROGRESS; giữ cùng status là hợp lệ |
| BR-12 | Không PATCH sang NEW/REOPENED; case đóng không cho đổi trạng thái bằng PATCH; reopen do consumer occurrence |
| BR-13 | Idempotency-Key UUID; retry không tăng audit do cùng lệnh; reuse key khác body trả 409 |
| BR-14 | data_as_of là watermark dữ liệu; generated_at là lúc tạo response; revision xe khác dataset revision |
| BR-15 | Correction/rebuild chạy trên DB test; không yêu cầu màn job hoặc hệ thống alert tự động mới |

Lưu ý SLA hiện có P1/P2/P3 dùng giờ làm việc 4/24/72 theo lịch VN cấu hình. MVP chỉ hiển thị due_at và sử dụng logic sẵn có; không xây lịch nghỉ lễ/SLA designer mới.
''')
# Field catalog is scoped to the MVP API contract and identity tables; no 206 future-business fields.
fieldrows=[]
meaning={
'snapshot_date':'Ngày snapshot nghiệp vụ +07','date':'Ngày báo cáo +07','scope_path':'Node báo cáo được chọn; phải nằm trong quyền','total_vehicles':'Tổng xe trong snapshot, gồm cả RETIRED','operational_count':'Số xe OPERATIONAL','maintenance_count':'Số xe MAINTENANCE','retired_count':'Số xe RETIRED','assigned_count':'Xe có tài xế active trong snapshot','unassigned_count':'Xe chưa có tài xế active','unassigned_over_7d':'Xe có unassigned_days >7','added_1d':'Xe mới xuất hiện trong scope so D−1; null thiếu mốc','removed_1d':'Xe biến mất khỏi scope so D−1; null thiếu mốc','added_7d':'Hiệu tập xe so D−7; null thiếu mốc','removed_7d':'Xe mất khỏi scope so D−7; null thiếu mốc','total_drivers':'Tài xế hiệu lực theo định nghĩa job nguồn','drivers_active':'Tài xế trạng thái ACTIVE trong tập hiệu lực','drivers_unassigned':'Tài xế không gắn xe trong snapshot','active_rate':'operational_count/total_vehicles; 0–1; null total=0',
'vehicle_id':'ID xe, giữ chính xác BIGINT','vin':'VIN nguồn, có legacy ngắn; không ép tất cả 17 ký tự','license_plate':'Biển số; có thể null','status':'Trạng thái của đúng thực thể, không dùng enum case cho xe','owning_tenant_path':'Path sở hữu xe trong snapshot','branch_path':'Path chi nhánh, có thể null','driver_id':'ID tài xế, không đồng nhất user_account_id','unassigned_days':'Số ngày liên tục không tài xế; ngày đầu là 0','is_new':'Xe xuất hiện ở D nhưng không D−1 theo job','status_changed':'Status khác snapshot D−1 khi có đủ mốc',
'organization_id':'ID tổ chức pháp nhân; có thể null trong user report','display_name':'Tên hiển thị tổ chức theo snapshot','root_tenant_path':'Root của organization; caller phải bao phủ root','tenant_count':'Số tenant trong org','branch_count':'Số nhánh của org','vehicle_count':'Số xe toàn org','driver_count':'Số tài xế toàn org','user_count':'Số user toàn org','active_user_count':'Số user active theo nguồn','never_logged_in_count':'Số user chưa ghi nhận đăng nhập','logged_in_7d_count':'Có thể null do nguồn không đủ last_login_at',
'user_account_id':'ID danh tính portal','tenant_path':'Path user/case theo contract đối tượng','email_domain':'Phần domain email, không chứa email đầy đủ','account_active':'Cờ active tài khoản; không thay membership','role_codes':'Danh sách role trong user snapshot','first_login_at':'Lần đầu đăng nhập; null chưa có dữ liệu','last_login_at':'Lần cuối đăng nhập nếu nguồn có','days_since_login':'Số ngày từ lần login cuối; null khi chưa biết','membership_status':'ACTIVE/SUSPENDED/EXPIRED theo nguồn',
'bucket_hour':'Mốc đầu giờ theo +07 trả Instant','component':'Thành phần hệ thống','route_template':'Mẫu route, không phải URL chứa thông tin cá nhân','total_requests':'Mọi request đúng nhóm/scope/cửa sổ','error_count':'Số CLIENT_ERROR/SERVER_ERROR/TIMEOUT','error_rate_pct':'error_count/total_requests×100; 0–100','client_error_4xx':'Số lỗi client nhóm 4xx','server_error_5xx':'Số lỗi server nhóm 5xx','timeout_count':'Số timeout, có thể HTTP status 0','p50_duration_ms':'Percentile_cont 50 của raw duration, ms','p95_duration_ms':'Percentile_cont 95, ms, không trung bình các p95','p99_duration_ms':'Percentile_cont 99, ms','error_category':'Nhóm lỗi; null nguồn chuẩn hóa theo query','error_code':'Mã lỗi; có thể null',
'id':'ID case dạng chuỗi hoặc khóa bảng identity theo ngữ cảnh','fingerprint':'Khóa gom các occurrence cùng loại theo detector','source':'Nguồn phát hiện lỗi','severity':'Mức P1/P2/P3','occurrence_count':'Số lần lỗi đã ghi nhận','first_seen_at':'Lần đầu thấy lỗi','last_seen_at':'Lần gần nhất thấy lỗi','assignee_user_id':'Người được giao dạng string, nullable; không đổi tùy ý sang BIGINT','resolution_note':'Ghi chú xử lý, có thể bỏ qua/đặt null theo PATCH','due_at':'Hạn xử lý theo lịch hiện có; nullable','resolved_at':'Thời điểm đóng, nullable','resolved_by':'Actor đóng do server xác định',
'vehicles_total':'Mẫu số từ Fleet đúng ngày/scope','vehicles_reporting':'Đếm row latest hợp quyền, kể cả row MISSING ở daily API','vehicles_silent':'Xe không có latest snapshot được phép đọc','vehicles_missing':'Không row hợp quyền hoặc row có status MISSING','reporting_rate':'vehicles_reporting/vehicles_total, 0–1, null total=0','avg_soh_pct':'SOH trung bình không null, đơn vị %','vehicles_soh_below_80':'Số xe SOH <80%; biên 80 không tính','vehicles_temp_alert':'Số xe nhiệt cell >55°C; ngưỡng demo','telemetry_revision':'Revision metric từng xe/ngày, không phải dataset revision','data_status':'Status snapshot như OK/PARTIAL/MISSING/STALE hoặc enum nguồn được giữ','odo_end_km':'ODO cuối ngày, km, nullable','soh_pct_last':'SOH cuối ngày, %, nullable','cell_temp_max_c':'Nhiệt cell cao nhất, °C, nullable','silent_hours':'Số giờ không thấy bản tin tính đến cuối ngày; nullable','job_run_id':'UUID lần build dữ liệu, nullable/che nếu ngoài scope',
'data_as_of':'Watermark dữ liệu, có thể null trước ledger đầu tiên','generated_at':'Thời điểm tạo response, khác watermark','revision':'Phiên bản dataset/projection; không phải telemetry_revision','next_cursor':'Cursor trang kế hoặc null','rebuilding':'Nguồn đang build; daily vẫn có thể trả snapshot cũ có nhãn','source_versions':'Token lifecycle của Fleet/Telemetry','source_revisions':'Counter ledger của hai nguồn','projection':'raw hoặc mv_telemetry_vehicle; giữ tính năng hiện có, không bắt buộc tối ưu mới','read_transaction_started_at':'Thời điểm bắt đầu snapshot đọc DB, không phải watermark'}
def snake(name):return re.sub(r'(?<!^)(?=[A-Z])','_',name).lower()
def record_fields(rel,record,group,source=None):
 text=(ROOT/rel).read_text();m=re.search(r'(?:public\s+)?record\s+'+re.escape(record)+r'\s*\((.*?)\)\s*\{',text,re.S)
 if not m:raise ValueError((rel,record))
 raw=m[1];raw=re.sub(r'//[^\n]*','',raw)
 # These records contain no nested generic fields except Meta maps; split after removing annotations.
 chunks=[];depth=0;start=0
 for i,ch in enumerate(raw):
  if ch=='<':depth+=1
  elif ch=='>':depth-=1
  elif ch==',' and depth==0:chunks.append(raw[start:i]);start=i+1
 chunks.append(raw[start:])
 for chunk in chunks:
  annotation=re.search(r'@JsonProperty\("([^"]+)"\)',chunk)
  chunk=re.sub(r'@\w+(?:\([^)]*\))?\s*','',chunk).strip()
  typ,name=chunk.rsplit(None,1);key=annotation[1] if annotation else snake(name)
  # Explicit digit spellings used by annotated API fields.
  key={'vehicles_soh_below80':'vehicles_soh_below_80','client_error4xx':'client_error_4xx','server_error5xx':'server_error_5xx'}.get(key,key)
  dtype={'LocalDate':'DATE / YYYY-MM-DD','Instant':'TIMESTAMP có timezone','long':'BIGINT / JSON number','int':'INTEGER','boolean':'BOOLEAN','String':'TEXT','BigDecimal':'DECIMAL','Double':'DECIMAL nullable','Integer':'INTEGER nullable','Long':'BIGINT nullable','UUID':'UUID','VehicleStatus':'ENUM xe','TelemetryStatus':'ENUM telemetry'}.get(typ,typ)
  nullable='Không' if typ in ['long','int','boolean'] else 'Có' if typ in ['Double','Integer','Long'] or key in ['license_plate','branch_path','driver_id','job_run_id','data_as_of','next_cursor','root_tenant_path','first_login_at','last_login_at','assignee_user_id','resolution_note','due_at','resolved_at','resolved_by','error_code','active_rate','reporting_rate'] else 'Theo nguồn/contract; không suy từ kiểu Java'
  fieldrows.append([group,key,dtype,nullable,meaning.get(key,'Giá trị theo DTO '+record),source or rel,'HT: contract API'])
record_fields('src/main/java/com/company/report/fleet/adapter/in/dto/FleetOverviewResponse.java','FleetOverviewResponse','Fleet.KPI')
record_fields('src/main/java/com/company/report/fleet/adapter/in/VehicleListController.java','Row','Fleet.Vehicle')
record_fields('src/main/java/com/company/report/identityreport/adapter/in/OrgOverviewController.java','Row','Organization')
record_fields('src/main/java/com/company/report/identityreport/adapter/in/UserListController.java','Row','UserReport')
record_fields('src/main/java/com/company/report/requestreport/adapter/in/RequestReportResponse.java','Hourly','ErrorReport.Hourly')
record_fields('src/main/java/com/company/report/requestreport/adapter/in/RequestReportResponse.java','Error','ErrorReport.TopErrors')
record_fields('src/main/java/com/company/report/errorcase/adapter/in/ErrorCaseResponse.java','ErrorCaseResponse','ActionList')
record_fields('src/main/java/com/company/report/telemetry/adapter/in/TelemetryReportResponse.java','Daily','Telemetry.Daily')
record_fields('src/main/java/com/company/report/telemetry/adapter/in/TelemetryReportResponse.java','Vehicle','Telemetry.Vehicle')
record_fields('src/main/java/com/company/report/telemetry/adapter/in/TelemetryReportResponse.java','Meta','Telemetry.Meta')
idp_specs={
'identity.user_account': [('id','BIGINT','Không','Khóa user; fixture synthetic, giữ chính xác'),('username','TEXT','Không','Lower-case, unique theo DDL; không coi là password'),('country_code','TEXT','Không','Mã 2 ký tự lower-case'),('keycloak_sub','TEXT','Không','Schema yêu cầu; fixture synthetic, không chứng minh đã tích hợp Keycloak'),('keycloak_realm','TEXT','Không','Unique cùng sub; realm demo theo seed'),('email','TEXT','Có điều kiện','email hoặc phone theo CHECK nguồn; dùng địa chỉ synthetic'),('phone','TEXT','Có điều kiện','email hoặc phone; không cần phone thật cho demo'),('display_name','TEXT','Có','Tên hiển thị demo'),('active','BOOLEAN','Không','Cờ nguồn; filter token hiện tại không tự kiểm tra'),('first_login_at','TIMESTAMPTZ','Có','Dữ liệu báo cáo nếu có'),('created_at','TIMESTAMPTZ','Không','Ngày tạo'),('updated_at','TIMESTAMPTZ','Không','Ngày sửa')],
'identity.tenant':[('id','BIGINT','Không','Khóa node'),('tenant_path','LTREE','Không','Đường dẫn cây, đối chiếu tên cột DDL thực tế trước seed'),('organization_id','BIGINT','Có','Tổ chức liên kết'),('parent_tenant_id','BIGINT','Có','Node cha; null root'),('country_code','TEXT','Không','Mã quốc gia')],
'identity.user_membership':[('id','BIGINT','Không','Khóa membership'),('user_account_id','BIGINT','Không','FK user'),('primary_tenant_id','BIGINT','Không','FK node'),('status','TEXT','Không','ACTIVE/SUSPENDED/EXPIRED'),('is_primary','BOOLEAN','Không','Cờ membership chính'),('active_from','TIMESTAMPTZ','Có','Đầu hiệu lực membership'),('active_until','TIMESTAMPTZ','Có','Cuối hiệu lực membership')],
'authz.app_role':[('role_code','TEXT','Không','PK; ADMIN/MANAGER/OPERATOR/VIEWER là giá trị ĐX, kiểm tra không xung đột role đã có'),('name','TEXT','Không','Tên vai trò'),('description','TEXT','Không','Mô tả'),('tier','role_tier_enum','Không','SYSTEM/BIZ_TYPE/BIZ_INSTANCE theo schema; role SYSTEM có biz_type_id null'),('biz_type_id','TEXT','Có điều kiện','Bắt buộc với tier nghiệp vụ theo CHECK'),('deprecated','BOOLEAN','Không','Không dùng role bị loại bỏ cho assignment mới'),('owner_tenant_path','LTREE','Có','Path chủ role nếu có')],
'authz.permission':[('permission_code','TEXT','Không','PK, format namespace:resource:action; write dùng report:error-case:write'),('namespace','TEXT','Không','Ví dụ report'),('resource','TEXT','Không','Ví dụ error-case'),('action','TEXT','Không','Ví dụ write'),('name','TEXT','Không','Nhãn quyền'),('description','TEXT','Không','Mô tả quyền'),('deprecated','BOOLEAN','Không','Trạng thái danh mục')],
'authz.user_role_assignment':[('id','BIGINT','Không','PK assignment'),('user_account_id','BIGINT','Không','FK user'),('role_code','TEXT','Không','FK app_role'),('country_code','TEXT','Không','Quốc gia lower-case'),('scope_node','LTREE','Không','Node grant đọc; khác tên scope_path query'),('scope_tenant_id','BIGINT','Có','FK tenant nếu gắn'),('scope_mode','TEXT','Không','SELF_ONLY/SELF_AND_CHILDREN/GLOBAL'),('active','BOOLEAN','Không','true và chưa revoke mới đọc'),('effective_from','TIMESTAMPTZ','Không','Bao gồm mốc bắt đầu'),('effective_until','TIMESTAMPTZ','Có','Loại trừ mốc kết thúc; null không hết hạn'),('assigned_by','BIGINT','Có','Người cấp'),('revoked_by','BIGINT','Có','Người thu hồi'),('revoked_at','TIMESTAMPTZ','Có điều kiện','Bắt buộc khi active=false theo CHECK')],
'authz.user_permission_grant':[('id','BIGINT','Không','PK direct grant'),('user_account_id','BIGINT','Không','FK user'),('country_code','TEXT','Không','Country phải khớp root scope'),('permission_code','TEXT','Không','FK permission'),('effect','TEXT','Không','ALLOW/DENY; DENY thắng'),('scope_tenant_path','LTREE','Không','Subtree áp dụng grant write'),('granted_by','BIGINT','Không','Actor cấp; FK user'),('granted_at','TIMESTAMPTZ','Không','Thời điểm cấp'),('active','BOOLEAN','Không','Trạng thái grant'),('revoked_at','TIMESTAMPTZ','Có điều kiện','active=false cần revoked_at; không có effective_until')]
}
for entity,specs in idp_specs.items():
 for key,typ,nullable,desc in specs:fieldrows.append([entity,key,typ,nullable,desc,'V1__source_schemas.sql; seed demo cần tuân thủ toàn bộ DDL','DL: schema; ĐX: dữ liệu và quy trình IDP demo'])
# DDL uses path and parent_id in source tenant; catalog must match source, not invented aliases.
tenantddl=(ROOT/'src/main/resources/db/migration/V1__source_schemas.sql').read_text().split('create table tenant\n',1)[1].split('alter table tenant',1)[0]
for row in fieldrows:
 if row[0]=='identity.tenant':
  if row[1]=='tenant_path' and re.search(r'^\s+path\s',tenantddl,re.M):row[1]='path';row[4]='Path gốc trong identity.tenant; rpt.dim_tenant đặt tên tenant_path'
  if row[1]=='parent_tenant_id' and re.search(r'^\s+parent_id\s',tenantddl,re.M):row[1]='parent_id';row[4]='ID node cha ở nguồn; đối chiếu dim parent_tenant_id'
# Add compact common request/PATCH fields with explicit optionality semantics.
requestfields=[('Request chung','scope_path','LTREE/string','Không','Bắt buộc kể cả GLOBAL; chỉ thu hẹp scope'),('Request ngày','date','DATE','Không','Ngày +07; không convert date-only sang UTC'),('Request lỗi','from','ISO timestamp','Không','Đầu [from,to), có timezone'),('Request lỗi','to','ISO timestamp','Không','Cuối loại trừ; tối đa 31 ngày'),('Request paging','cursor','Opaque string','Có','Do server cấp; đổi filter/version thì đọc lại'),('Request paging','limit/page_size','INTEGER','Có','1..200 theo tên param từng route; không dùng nhầm'),('PATCH case','Idempotency-Key','UUID header','Không','Khóa chống trùng lệnh'),('PATCH case','status','ENUM','Không','Trạng thái đích hợp lifecycle'),('PATCH case','assignee_user_id','TEXT','Có','Bỏ qua giữ nguyên; null xóa; không đổi kiểu hiện có'),('PATCH case','resolution_note','TEXT','Có','Bỏ qua giữ nguyên; null xóa'),('Auth header','Authorization','Bearer credential','Không','Không đưa giá trị token vào tài liệu/file dữ liệu')]
for group,key,typ,nullable,desc in requestfields:fieldrows.append([group,key,typ,nullable,desc,'Controller/contract route hiện có','HT'])
body=r'''## 1. Phạm vi và cách dùng

Chỉ giữ trường phục vụ sáu nhóm MVP: response báo cáo, tham số cần dùng và cột identity/authz để seed IDP. Không mang toàn bộ trường xe, raw telemetry hoặc thực thể bảo trì/sạc/kho vào phạm vi phải triển khai. Mỗi dòng mô tả field theo đúng ngữ cảnh; cùng tên ở hai API có thể có công thức khác nhau.

Các trường API được đối chiếu DTO hiện tại; bảng IDP là danh sách cột cần dùng, không thay thế toàn bộ DDL. Kiểu SQL/logic và JSON cần phân biệt: API có BIGINT dạng number, client JS/Excel phải giữ chính xác; không tự thay contract sang string. “Theo nguồn/contract” cần giữ nullable từ DB/query, không suy NOT NULL chỉ vì DTO dùng String.

Danh sách không chứa giá trị cá nhân, ciphertext hay token. Vai trò mới và tài khoản IDP là dữ liệu synthetic đề xuất; không chứng minh đã nạp vào DB.

## 2. Quan hệ tối thiểu

```mermaid
erDiagram
 USER_ACCOUNT ||--o{ USER_MEMBERSHIP : belongs
 TENANT ||--o{ USER_MEMBERSHIP : contains
 USER_ACCOUNT ||--o{ USER_ROLE_ASSIGNMENT : receives
 APP_ROLE ||--o{ USER_ROLE_ASSIGNMENT : grants_scope
 TENANT ||--o{ USER_ROLE_ASSIGNMENT : limits
 USER_ACCOUNT ||--o{ USER_PERMISSION_GRANT : receives
 PERMISSION ||--o{ USER_PERMISSION_GRANT : permits_or_denies
 VEHICLE_SNAPSHOT ||--o{ TELEMETRY_SNAPSHOT : measured_by_day
```

Quan hệ cuối là join theo ngày/vehicle và chọn revision, không khẳng định FK vật lý. Root organization cần được caller bao phủ để đọc tổng org. Driver không phải user_account; nguồn UAT có driver không có tài khoản, không tạo user chỉ để join report.

## 3. Danh mục trường theo nhóm

'''
for group in dict.fromkeys(r[0] for r in fieldrows):body+='\n### '+group+'\n\n'+table(['Nhóm','Field','Kiểu','Nullable','Định nghĩa/quy tắc','Nguồn','Bằng chứng'],[r for r in fieldrows if r[0]==group])
body+=r'''
## 4. Trường không cần làm trong MVP

Không yêu cầu thiết kế bảng charging_session, work_order, expense, inspection, inventory hoặc reservation. Không bắt buộc parse 102 trường raw telemetry; dùng dữ liệu chuẩn hóa và job đã có. Pin SOC/điện áp/dòng latest trong sample chỉ dùng tham khảo nếu chưa có endpoint đáp ứng, không tự thêm vào response telemetry daily/vehicles. Giữ mã nguồn hiện có, không xóa bảng/cột chỉ vì BRD đã thu gọn.
'''
write('04_Tu_Dien_Du_Lieu_MVP.md','Từ điển trường dữ liệu sáu phân hệ',body)
apirows=[['Fleet Overview','GET /reports/fleet-overview','date,scope_path','KPI Fleet và metadata'],['Fleet Overview','GET /reports/vehicles','date,scope_path,status/cursor/limit theo route','Xe snapshot; limit mặc định 50, tối đa 200'],['Organization/User','GET /reports/org-overview','date,scope_path','Tổng org, chỉ caller phủ root'],['Organization/User','GET /reports/users','date,scope_path,role,never_logged_in,cursor,limit','Danh sách user không lộ full email/tên'],['Error Report','GET /reports/requests/hourly','scope_path,from,to,component,route','Tối đa 31 ngày/1000 dòng; p95 raw ms'],['Error Report','GET /requests/top-errors','Như hourly; limit 1..100','Top nhóm lỗi; rate 0–100'],['Action List','GET /action-list','scope_path,status,severity,component,assignee,sort,page_size,cursor','Mặc định ca mở; page tối đa 200'],['Action List','PATCH /action-list/{id}','scope_path,Idempotency-Key,status,assignee_user_id,resolution_note','Quyền ghi riêng; response object case'],['Action List','GET /action-list/export.csv','scope_path và filters như list','CSV theo quyền; giới hạn cap; manifest'],['Telemetry','GET /telemetry/daily','date,scope_path','Daily object; reporting_rate 0–1'],['Telemetry','GET /telemetry/vehicles','date,scope_path,data_status,page_size,cursor,sort=VEHICLE_ID','Một row Fleet vehicle; latest telemetry hợp quyền'],['IDP demo','Bearer filter + seed/script quản trị','Token server-map; role/scope/grant','Không có API login/role CRUD mới trong phạm vi']]
write('05_Du_Lieu_API_Va_Cach_Demo.md','Dữ liệu, API, báo cáo và cách trình diễn',r'''
## 1. Nguồn dữ liệu đủ cho đồ án

| Nguồn | Sử dụng trong MVP | Giới hạn |
| --- | --- | --- |
| datauat/biz_vehicle, biz_driver, biz_asset_assignment JSON | Tham chiếu xe/tài xế/phân công; 168 xe, 304 tài xế, 214 assignment tại lần khảo sát | Không phải đủ identity/authz và không đủ lịch sử mọi thuộc tính |
| telemetry_sample (2) | ODO, trip, latest battery, device map và edge cases; 30 ngày 03/09–02/10/2026 | Tự sinh; 4.276 ODO và 4.710 trip; latest pin không dựng đủ lịch sử SOH |
| Seed V13/V15 và fixture identity/authz của project | Cây tổ chức, user và quyền để demo Organization/User/IDP | Cần đối chiếu path; có thể dùng user synthetic, không gọi là dữ liệu người dùng thật |
| Fixture requestreport/scoped-requests.sql và bench seed | Dữ liệu Error Report | Chưa có collector request log production trong project |
| Fixture actionlist/scoped-cases.sql và occurrence test | Ca lỗi có status/severity/assignee để demo | Tránh nhầm case phần mềm với lỗi kỹ thuật xe |

Chọn một bộ dữ liệu nhất quán trước buổi demo. Có thể dùng dataset project seed cho toàn bộ năm báo cáo và bộ telemetry_sample riêng để minh họa correction; nếu hai bộ khác cây/path/ngày phải ghi rõ, không ghép số liệu để khẳng định đối soát chéo. Mọi fixture chỉ nạp trên DB demo riêng, có hướng dẫn reset và dữ liệu tham chiếu.

## 2. API sử dụng lại

'''+table(['Nhóm','Route/cơ chế','Input chính','Output/giới hạn'],apirows)+r'''

Các route report trả data/meta theo contract; PATCH trả object case; CSV là attachment. 401 thiếu/sai token; 403 scope/quyền không hợp lệ; 409 chuyển trạng thái/idempotency conflict; 422 validation/cursor; 503 timeout/DB không sẵn sàng. Legacy có route dùng 400, nhưng MVP ưu tiên các route trong bảng. Không tạo thêm API vì thay đổi tài liệu.

## 3. Cách trình bày với ít công sức

SCR-01 Fleet: tận dụng dashboard Fleet hiện có; nếu thiếu danh sách/filter thì demo qua API client. Hiển thị date/scope, tổng/status, assigned/unassigned, active_rate, biến động và watermark.

SCR-02 Organization/User: dùng API client hoặc một bảng báo cáo; org counts và user list với role/never_logged_in. Không cần form tạo organization/user.

SCR-03 Error Report: bảng hourly và Top Errors bằng dashboard/API; dùng filter thời gian/component/route, số request, số lỗi, error rate và p95. Nêu “Dữ liệu minh họa” khi dùng fixture.

SCR-04 Action List: dashboard/API để tra cứu; API client để PATCH và CSV. Không bắt buộc làm nút sửa trong Grafana. Bản demo gồm viewer bị chặn và operator được cập nhật cùng một case.

SCR-05 Telemetry: dashboard có sẵn hoặc API daily/list; hiển thị reporting/missing/silent/SOH/nhiệt và metadata. Dùng một case đến muộn để giải thích revision. Không làm bản đồ hoặc lịch sử SOH giả.

IDP không có màn hình bắt buộc; nộp ma trận role/scope/grant và script/fixture, cộng response trước/sau thu hồi. Các panel cũ dùng legacy contract không tự được coi là khớp daily: khi chưa sửa SQL/panel, nhãn phải ghi nguồn hoặc demo KPI chuẩn qua daily API.

Lọc ngày/scope phải dùng cùng giá trị khi đối soát Fleet/Telemetry. Timestamp hiển thị +07, date-only giữ nguyên. NULL hiển thị “Chưa có dữ liệu”; request lỗi hiển thị lỗi/trace ID, không giả count=0. Nếu dùng API client, các trạng thái này được minh họa bằng response và thuyết minh, không phát sinh yêu cầu frontend riêng.

## 4. Các công thức phải chốt để báo cáo đúng

| Chỉ số | Công thức/đơn vị dùng trong MVP |
| --- | --- |
| Fleet total | Tổng OPERATIONAL+MAINTENANCE+RETIRED = assigned+unassigned |
| Active rate | operational/total, 0–1; format % nhân 100 đúng một lần |
| Unassigned >7d | unassigned_days >7, không phải >=7 |
| Added/removed | Hiệu tập ID trong scope giữa D và D−1/D−7; thiếu mốc null |
| Telemetry reporting | Count latest row hợp quyền, kể cả row MISSING ở /telemetry/daily |
| Telemetry silent | Xe Fleet không có latest row được phép đọc |
| Telemetry missing | Không latest hợp quyền hoặc row MISSING; có thể khác silent |
| Telemetry reporting_rate | reporting/total, 0–1, null nếu total=0 |
| SOH/nhiệt | avg không null; cảnh báo SOH<80%, cell_temp>55°C, ngưỡng demo |
| Error rate | (CLIENT_ERROR+SERVER_ERROR+TIMEOUT)/mọi request ×100 |
| p95 | percentile_cont trên raw duration đúng nhóm, ms |

Ground truth sample định nghĩa vehicles_reporting chỉ gồm OK/PARTIAL và rate 0–100; khác daily API. MVP chọn daily API làm chuẩn báo cáo telemetry. Ground truth chỉ nghiệm thu quy tắc bộ mẫu tương ứng, không dùng trực tiếp để assert reporting_rate của daily. Nếu dashboard legacy còn reporting_rate_pct 0–100, phải đổi nhãn/chuyển đơn vị khi trình bày, không tự so hai số như cùng thang.

## 5. Yêu cầu phi chức năng vừa đủ

| Mã | Yêu cầu | Cách chứng minh |
| --- | --- | --- |
| NFR-01 | API xác thực, scope và write grant ở backend | Demo 401/403/SELF_ONLY/DENY; quyền không dựa vào ẩn UI |
| NFR-02 | Không lộ token/PII trong báo cáo và artifact | Credential qua env/API-client secret, user report giữ email_domain; kiểm tra file nộp |
| NFR-03 | Kết quả đúng và không ghi dở | Đối soát counts, null/rate; retry case; một correction; dùng transaction có sẵn |
| NFR-04 | Truy vết được xử lý lỗi | Case audit/idempotency; metadata/run ID của báo cáo; nhật ký thay đổi cấu hình IDP |
| NFR-05 | Có thể chạy lại trên môi trường đồ án | README prerequisites, nạp/reset DB riêng, start backend/Grafana và bộ request demo |
| NFR-06 | Ghi nhận hiệu năng thật | Chạy một bộ request trên 168 xe hoặc dataset demo đã chốt, ghi máy/số dòng/thời gian; timeout API theo cấu hình hiện có |

Không đưa availability production, tải lớn, HA, auto-scaling, MFA, vận hành nhiều quốc gia, thảm họa hoặc benchmark cache/MV thành điều kiện qua môn. Những phần đã có có thể dùng nhưng không phát triển thêm chỉ để đủ tài liệu.

## 6. Kịch bản bảo vệ 15–20 phút đề xuất

1) Giới thiệu phạm vi và dữ liệu; 2) Manager xem Fleet và Organization/User; 3) Error Report chỉ ra nhóm request lỗi; 4) Viewer xem case nhưng PATCH bị 403, Operator nhận/xử lý/retry và xuất CSV; 5) Telemetry tổng hợp/xe thiếu dữ liệu/biên SOH; 6) Thu hồi write grant và request mới bị chặn; 7) Nếu đủ thời gian chạy correction hoặc trình bày artifact lần chạy đã lưu. Thứ tự và thời lượng là gợi ý, không cam kết lịch thực hiện.
''')
# UAT links every requirement; small baseline plus a few targeted regression scenarios.
uat=[]
def addcase(cid,refs,pre,steps,expected,priority='Bắt buộc'):
 uat.append([cid,refs,pre,steps,expected,priority,'Chưa thực thi','Điền actual; response/ảnh/query/audit; commit/dataset/ngày test'])
for r in requirements:
 code,module,title,actor,pre,flow,rules,expected,source,priority=r
 addcase('UAT-'+code[3:],code,pre,flow,expected)
extras=[
('AUTH-01','FR-IDP-01','Có URL API, không token hoặc token lạ','Gọi một read và một PATCH','401, không dữ liệu, không log secret'),
('SCOPE-01','FR-IDP-04; FR-FLT-01; FR-TEL-02','Cây có xe node cha, con và nhánh B','User SELF_ONLY gọi cha; operator nhánh A gọi B','SELF_ONLY không thấy xe con; nhánh B ngoài quyền trả 403'),
('ORGROOT-01','FR-ORG-01','User chỉ có quyền nhánh con của org','GET org-overview ở scope nhánh','Không trả tổng toàn organization; kết quả theo filter hiện có có thể rỗng'),
('DENY-01','FR-IDP-03; FR-ACT-02','Có read scope và ALLOW write; thêm DENY cùng country/scope','PATCH case; sau đó GET cùng case theo quyền','PATCH 403, quyền đọc vẫn có; case không bị sửa'),
('RATE-01','FR-TEL-01; FR-FLT-01','Fixture total=0 và row telemetry MISSING','Gọi daily và Fleet, so rate/null','Total=0 rate null; MISSING row có thể thuộc reporting theo API; không assert theo sample rate'),
('BOUNDARY-01','FR-TEL-03','SOH 80,0/79,9; nhiệt 55/55,1','Tính daily trên fixture','Chỉ 79,9 thuộc SOH alert; chỉ 55,1 thuộc temp alert'),
('LATEST-01','FR-TEL-02','Latest telemetry ngoài scope, bản cũ trong scope','GET list/daily','Không fallback metric/revision/job ID của revision cũ'),
('LOG-01','FR-ERR-01; FR-ERR-02','Fixture TIMEOUT HTTP 0 và route chỉ success','Đọc hourly/top-errors','TIMEOUT vẫn là lỗi; success-only không có nhóm lỗi; p95 từ raw'),
('CASE-01','FR-ACT-02; FR-ACT-03','Case đã đóng hoặc key đã dùng','PATCH closed→IN_PROGRESS; reuse UUID với body khác','409; không thêm tác động do lệnh bị từ chối'),
('PAGE-01','FR-ACT-01; FR-TEL-02','Có cursor trang đầu','Đổi filter hoặc correction làm source version đổi rồi dùng cursor cũ','422, tải lại trang đầu; không trả dữ liệu lẫn filter'),
('ID-01','FR-FLT-02','Xe có ID 18 chữ số và biển số null','API→client/Excel→đối chiếu lại ID','Không làm tròn ID; plate null không chặn xem xe'),
('REVOKE-01','FR-IDP-02; FR-IDP-03','Operator có role và direct grant write','Chuyển sang VIEWER bằng quy trình demo; revoke write, gọi PATCH mới','403; có nhật ký before/after; không giả role name tự thu hồi direct grant')]
for cid,refs,pre,steps,expected in extras:addcase('UAT-'+cid,refs,pre,steps,expected)
write('06_UAT_Va_Truy_Vet.md','Kế hoạch UAT và truy vết yêu cầu MVP',r'''
## 1. Quy mô và điều kiện nghiệm thu

Mọi kịch bản dưới đây chưa thực thi tại lúc biên soạn. Mỗi requirement có một ca chính; các ca bổ sung tập trung quyền, số liệu và xử lý lặp. Không bắt buộc viết bộ E2E frontend hoặc kiểm thử hệ thống doanh nghiệp. Dùng lại unit/integration tests trong repo khi phù hợp, nhưng kết quả UAT vẫn cần actual và bằng chứng của phiên bản nộp.

Đầu vào: DB demo riêng; dữ liệu và path nhất quán; năm profile tài khoản synthetic; backend chạy; API client và dashboard sẵn; ghi commit/config/timezone/dataset. Nếu fixture thiếu tham chiếu, sửa bộ nạp trên môi trường riêng trước demo, không tự kết luận nguồn UAT sai.

Tiêu chí ra: sáu phân hệ có minh chứng; tất cả yêu cầu bắt buộc và ca quyền/tính đúng trọng yếu đạt; không còn lỗi rò quyền hoặc sửa case trái phép; trường hợp hạn chế khác được ghi rõ và giảng viên chấp nhận. Không đánh dấu pass trước khi thực hiện. Nộp hướng dẫn tái lập và danh sách hạn chế.

## 2. Danh sách UAT

'''+table(['Case','Yêu cầu','Tiền điều kiện','Bước','Expected','Ưu tiên','Trạng thái','Bằng chứng cần điền'],uat)+r'''
## 3. Ma trận truy vết

'''+table(['Requirement','Nhóm','UAT'],[[r[0],r[1],', '.join(u[0] for u in uat if r[0] in u[1].split('; '))] for r in requirements])+r'''
## 4. Gợi ý dùng test có sẵn

Chọn ScopeAccessTest/ScopeGrantIntegrationTest cho phạm vi; ActionListWriteIntegrationTest cho write/idempotency; TelemetryReportHttpIntegrationTest cho daily/latest; RequestReportHttpIntegrationTest cho lỗi request; FleetTelemetryReconciliationTest cho mẫu số; test snapshot/org/user tương ứng. Việc tài liệu liệt kê test không có nghĩa chúng đã chạy đạt. Chỉ chạy môi trường PostgreSQL/Redis kiểm thử riêng theo README, không reset UAT thật.

Phụ lục raw telemetry, toàn bộ schema J1/J2, export Parquet, stress test đa replica và backup/disaster drill của bản 1.0 không là deliverable bắt buộc 1.1. Những tính năng đã tồn tại không bị xóa khỏi project.
''')
write('07_Ke_Hoach_Hoan_Thanh_Va_Mo_Rong.md','Kế hoạch hoàn thành, nguồn tham khảo và mở rộng sau đồ án',r'''
## 1. Bốn mốc hoàn thành

| Mốc | Công việc | Sản phẩm để kiểm tra |
| --- | --- | --- |
| M1 Chạy được dữ liệu và quyền | Khởi động backend/DB; chọn dataset; chuẩn bị user/role/scope; thử GET 200/401/403 | Hướng dẫn chạy, danh mục fixture, ma trận quyền, nhật ký seed |
| M2 Hoàn thành báo cáo đọc | Fleet, Organization/User, Error Report, Telemetry; đối soát rate/null/total | Dashboard/API collection, query/response và ảnh đối soát |
| M3 Hoàn thành Action List và IDP demo | List/PATCH/CSV, lifecycle, retry, DENY/revoke; IDP bằng script | Bộ request theo role, audit case và log thay đổi grant |
| M4 Nghiệm thu và nộp | Chạy UAT, sửa lỗi trọng yếu, lưu bằng chứng, một correction, chuẩn bị bảo vệ | BRD 1.1, Excel UAT actual, hướng dẫn và kịch bản demo |

Không đặt lịch 4 tuần hay số ngày cố định khi chưa biết thời gian còn lại. Làm theo thứ tự mốc; phần mã đã có chỉ cần xác minh và tận dụng. Chỉ mở rộng khi M4 hoàn tất.

## 2. Việc cần bổ sung ít nhất

Chuẩn bị fixture identity/authz nhỏ nếu nguồn thiếu; một quy trình/script cấp/thu hồi role và direct grant có log; bộ request API-client theo role; chỉnh nhãn/đơn vị báo cáo khi panel cũ không khớp contract; bổ sung README và evidence UAT. Chỉ sửa backend khi kiểm tra cho thấy lỗi hoặc thiếu hành vi bắt buộc. Không viết lại engine report, IdP server, frontend riêng hoặc collector production.

## 3. Ba lựa chọn đã chốt cho phạm vi này

Q1: Dùng /telemetry/daily làm chuẩn KPI MVP; ground truth sample dùng theo định nghĩa riêng khi test generator/correction. Q2: IDP demo dùng token-map + role assignment + direct write grant; không xây SSO. Q3: Tận dụng Grafana/API client, giao diện mới là tùy chọn. Các lựa chọn này thu gọn workload và phải được trình bày khi duyệt đồ án.

Cần giảng viên xác nhận bộ dữ liệu và hình thức demo đủ yêu cầu môn học. Đây là bước rà soát phạm vi học thuật, không là điều kiện chặn việc chuẩn bị phần đã được yêu cầu.

## 4. Rủi ro nhỏ cần theo dõi

| Rủi ro | Cách xử lý trong đồ án |
| --- | --- |
| Thiếu identity/role/permission thực tế | Dùng synthetic fixture, ghi nguồn và giới hạn; không giả dữ liệu thật |
| Path/date giữa UAT và seed không khớp | Chọn dataset thống nhất, công bố mapping; demo riêng nếu chưa thể hợp nhất |
| Sample/API khác reporting và % | Chốt route daily; nhãn định nghĩa; test riêng từng contract |
| Role và direct write grant không tự đồng bộ | Quy trình cấp/thu hồi cả hai; UAT revoke sau đổi OPERATOR→VIEWER |
| Account active=false chưa được filter kiểm tra | Revoke grant hoặc bỏ token server; không demo khả năng chưa có |
| Dashboard đọc DB vượt quyền API | Dùng dashboard nội bộ với dữ liệu synthetic; chứng minh tenant isolation qua API. Không cung cấp dashboard chung cho nhiều khách hàng |
| Thiếu thời gian frontend/tích hợp thật | Dùng API client/Grafana và dữ liệu fixture, không bổ sung hạng mục ngoài MVP |

## 5. Nguồn tham khảo sử dụng

PDF /home/tts/Downloads/BRD_Tham_Khao_Fleetio_Tieng_Viet.pdf: BRD-17 và mục 5 ma trận quyền là cơ sở tổ chức phần IDP. PDF là phân tích tham khảo, không là đặc tả IDP thật; ADMIN/MANAGER/OPERATOR/VIEWER và giới hạn MVP là thiết kế đồ án.

Project: README.md; docs/data-dictionary-j1.md, docs/data-dictionary-j2.md; các contract w5-telemetry-query-contract, w5-action-list-query-contract, w5-request-report-query-contract; adapter/in responses và controllers; access ReportCallerFilter, ReportAccessService, PostgresScopeGrantReader, PermissionChecker, PostgresPermissionGrantReader; V1 schema identity/authz; V13/V15 seed; fixture/test các phân hệ. Không mặc định bảng có trong V1 đồng nghĩa chức năng đã triển khai.

Dữ liệu: /home/tts/Downloads/datauat và /home/tts/Downloads/telemetry_sample (2), đặc biệt README và ground_truth/edge_cases.json. Bản 1.0 giữ kiểm kê nguồn/profile chi tiết để tham khảo khi cần, không còn là baseline bắt buộc.

## 6. Hướng mở rộng — chỉ ghi nhận

Ưu tiên sau đồ án có thể là: frontend riêng, xác thực SSO/Keycloak thật, màn quản trị user/role, read permission từng module, request log collector, SOH history đủ nguồn. Sau đó mới cân nhắc tác nghiệp xe/driver/phân công, sạc, bảo trì, chi phí hoặc kho. Không thiết kế field/UAT cho các mục này trong 1.1; khi làm mới mở rộng BRD.

## 7. Thuật ngữ cần dùng

IDP: nhóm danh tính/quyền, hiện demo bằng token map. Role: nhóm vai trò, không tự thay direct permission trong code. Permission: hành động cho phép, MVP write case. Scope: phạm vi node/cây. Snapshot: ảnh theo ngày. Rollup: tổng theo scope. SOC/SOH: mức pin/sức khỏe pin. Error Report: thống kê request lỗi. Action List: các ca lỗi cần xử lý. Revision: phiên bản dữ liệu, khác giờ tải response. UAT: nghiệm thu bằng dữ liệu và kết quả thực tế.

Phiên bản 1.1 là dự thảo để sinh viên/giảng viên thống nhất; không gắn Approved hay UAT Passed khi chưa có bằng chứng.
''')

# Portable export: no external dependencies; every spreadsheet value is text.
def excel_col(n):
 s=''
 while n:n,r=divmod(n-1,26);s=chr(65+r)+s
 return s
sheets=[
 ('Huong_dan', [['Nội dung','Hướng dẫn'],['Phiên bản','1.1 — MVP 6 phân hệ'],['Trạng thái','Dự thảo, UAT chưa thực thi'],['Phạm vi','Fleet Overview; Organization/User; Error Report; Action List; Telemetry; IDP'],['Role/permission','Read theo scope; write case cấp direct grant; không có module read permission riêng'],['Field','Chỉ dữ liệu phục vụ MVP; NULL/nguồn được nêu theo nhóm'],['Nghiệm thu','Điền Actual và bằng chứng cho từng UAT; không hiểu Expected là Passed']]),
 ('Fields', [['Nhóm','Field','Kiểu','Nullable','Định nghĩa/quy tắc','Nguồn','Bằng chứng']]+fieldrows),
 ('Requirements', [['ID','Phân hệ','Tên yêu cầu','Tác nhân','Tiền điều kiện','Luồng','Quy tắc/ngoại lệ','Tiêu chí chấp nhận','Nguồn','Ưu tiên']]+requirements),
 ('UAT', [['Case','Requirements','Tiền điều kiện','Bước','Expected','Ưu tiên','Trạng thái','Bằng chứng/Actual']]+uat),
 ('IDP_Roles', [['Role','Nhiệm vụ','Scope','Case write','Quản trị']]+roles),
 ('IDP_Permissions', [['Quyền/khái niệm','Tác dụng','Cơ chế','Điều kiện']]+permissions),
 ('API', [['Nhóm','Route/cơ chế','Input','Output/giới hạn']]+apirows)
]
CT='http://schemas.openxmlformats.org/package/2006/content-types';SS='http://schemas.openxmlformats.org/spreadsheetml/2006/main';REL='http://schemas.openxmlformats.org/officeDocument/2006/relationships'
with zipfile.ZipFile(OUT/'BRD_B2B_Xe_Dien_Data_Dictionary_UAT.xlsx','w',zipfile.ZIP_DEFLATED) as z:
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
(OUT/'BRD_B2B_Xe_Dien_Tong_Hop.html').write_text('''<!doctype html><html lang="vi"><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>BRD B2B quản lý xe điện</title><style>body{font:16px/1.6 system-ui,sans-serif;color:#173047;background:#f2f5f9;margin:0}main{max-width:1440px;margin:auto;background:white;padding:40px}h1,h2,h3{line-height:1.3;color:#123d60}h1{border-bottom:3px solid #16a085;padding-bottom:16px}article{margin-top:64px}.table{overflow:auto}table{border-collapse:collapse;width:100%;font-size:13px;margin:20px 0}td,th{border:1px solid #cad5df;padding:8px;text-align:left;vertical-align:top;min-width:110px;overflow-wrap:anywhere}th{background:#eaf2f8}pre{background:#edf2f7;overflow:auto;padding:16px;font-size:12px}a{color:#075f8c}@media print{body{background:white}main{padding:0}article{break-before:page}td,th{min-width:0;font-size:8px;padding:4px}h2,h3{break-after:avoid}tr{break-inside:avoid}}@page{size:A4 landscape;margin:15mm}</style><main><h1>BRD đồ án B2B xe điện — 6 phân hệ</h1><p>Phiên bản 1.1 • 22/10/2026 • Dự thảo để thẩm định. Dùng Word để chỉnh sửa, Excel để rà soát trường và UAT.</p><ol>'''+nav+'</ol>'+''.join(htmlparts)+'</main></html>')
with zipfile.ZipFile(OUT/'BRD_B2B_Xe_Dien_Tong_Hop.docx','w',zipfile.ZIP_DEFLATED) as z:
 z.writestr('[Content_Types].xml',f'<Types xmlns="{CT}"><Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/><Default Extension="xml" ContentType="application/xml"/><Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/><Override PartName="/word/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.styles+xml"/></Types>')
 z.writestr('_rels/.rels',f'<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="{REL}/officeDocument" Target="word/document.xml"/></Relationships>')
 z.writestr('word/_rels/document.xml.rels',f'<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="{REL}/styles" Target="styles.xml"/></Relationships>')
 styles=f'<w:styles xmlns:w="{W}"><w:docDefaults><w:rPrDefault><w:rPr><w:rFonts w:ascii="Calibri" w:hAnsi="Calibri"/><w:sz w:val="22"/></w:rPr></w:rPrDefault></w:docDefaults><w:style w:type="paragraph" w:default="1" w:styleId="Normal"><w:name w:val="Normal"/></w:style>'
 for lv in range(1,7):styles+=f'<w:style w:type="paragraph" w:styleId="Heading{lv}"><w:name w:val="heading {lv}"/><w:basedOn w:val="Normal"/><w:pPr><w:keepNext/><w:spacing w:before="220" w:after="100"/><w:outlineLvl w:val="{lv-1}"/></w:pPr><w:rPr><w:b/><w:color w:val="123D60"/><w:sz w:val="{34-lv*2}"/></w:rPr></w:style>'
 z.writestr('word/styles.xml',styles+'<w:style w:type="paragraph" w:styleId="Code"><w:name w:val="Code"/><w:rPr><w:rFonts w:ascii="Consolas" w:hAnsi="Consolas"/></w:rPr></w:style></w:styles>')
 front=wp('BỘ TÀI LIỆU BRD','Heading1')+wp('MVP báo cáo và giám sát đội xe điện — đồ án sinh viên','Heading2')+wp('Phiên bản 1.1 | Ngày 22/10/2026 | Dự thảo đầy đủ để thẩm định')+wp('MỤC LỤC','Heading2')+''.join(wp(f'{i+1}. {title}') for i,(_,title,_) in enumerate(DOCS))+wp('Các heading có thể điều hướng trong Navigation Pane của Word. Sơ đồ Mermaid có mã nguồn để hiệu chỉnh; Excel đi kèm dùng rà soát các bảng nhiều cột.')+'<w:p><w:r><w:br w:type="page"/></w:r></w:p>'
 z.writestr('word/document.xml',f'<?xml version="1.0" encoding="UTF-8" standalone="yes"?><w:document xmlns:w="{W}"><w:body>'+front+''.join(wordparts)+'<w:sectPr><w:pgSz w:w="16838" w:h="11906" w:orient="landscape"/><w:pgMar w:top="700" w:right="700" w:bottom="700" w:left="700"/></w:sectPr></w:body></w:document>')
for filename,headers,rows in [('data_dictionary_mvp.csv',sheets[1][1][0],fieldrows),('requirements.csv',sheets[2][1][0],requirements),('uat_cases.csv',sheets[3][1][0],uat),('idp_roles.csv',sheets[4][1][0],roles),('idp_permissions.csv',sheets[5][1][0],permissions)]:
 with (OUT/filename).open('w',encoding='utf-8-sig',newline='') as f:w=csv.writer(f);w.writerow(headers);w.writerows(rows)
readme=f'''# BRD 1.1 — Phạm vi đồ án sinh viên

Bản hiện hành đã thu gọn còn **6 phân hệ, {len(requirements)} yêu cầu và {len(uat)} ca UAT**. Chỉ giữ Fleet Overview, Organization/User, Error Report, Action List, Telemetry và IDP. Có {len(fieldrows)} dòng mô tả trường theo ngữ cảnh API/identity; không phải {len(fieldrows)} cột DB mới cần tạo. Không yêu cầu triển khai lại phần project đã có.

- [Word tổng hợp](BRD_B2B_Xe_Dien_Tong_Hop.docx)
- [Excel dữ liệu, yêu cầu, IDP và UAT](BRD_B2B_Xe_Dien_Data_Dictionary_UAT.xlsx)
- [HTML đọc trên trình duyệt](BRD_B2B_Xe_Dien_Tong_Hop.html)
- [Tải toàn bộ gói 1.1](Bo_Tai_Lieu_BRD_B2B_Xe_Dien_v1.1_Do_An.zip)

## Bảy tài liệu nội dung

'''+''.join(f'{i+1}. [{title}]({name})\n' for i,(name,title,_) in enumerate(DOCS))+'''
## Quyết định giúp hoàn thành

Tận dụng backend + Grafana/API client; không bắt buộc frontend mới. Fleet/Org/User/Error/Telemetry là phần đọc; Action List có PATCH/CSV. IDP dùng token demo, 4 role cố định và seed/script cấp/thu hồi scope/write grant. Tham khảo BRD-17 và ma trận quyền của PDF Fleetio, phân biệt rõ thiết kế role với cơ chế đang có trong mã.

SSO, MFA, CRUD user/xe/tài xế, bảo trì, sạc, kho, chi phí, mobile và tích hợp thiết bị thực chỉ là hướng mở rộng; không có requirement/UAT bắt buộc trong 1.1. Bản 1.0 ở thư mục cha giữ làm tham khảo lịch sử, không còn là baseline đồ án.

## Chỉnh sửa và sinh lại

Nội dung chuẩn nằm trong tools/build_documents.py. Chạy `python3 docs/brd-b2b-ev/v1.1-do-an/tools/build_documents.py` từ project để sinh đồng bộ Markdown/Word/HTML/Excel/CSV/ZIP. Script đọc source DTO/schema để lấy tên field, không thay đổi code ứng dụng/DB. Sửa nội dung trong script trước khi sinh lại; chỉnh Markdown trực tiếp sẽ bị ghi đè.

UAT chưa thực thi; file Word/Excel được kiểm tra cấu trúc ZIP/XML, chưa xác minh bố cục bằng Word/Excel thật. Mermaid giữ dạng mã có thể chỉnh sửa. Không chứa dữ liệu cá nhân hoặc credential thật.
'''
(OUT/'README.md').write_text(readme)
with zipfile.ZipFile(OUT/'Bo_Tai_Lieu_BRD_B2B_Xe_Dien_v1.1_Do_An.zip','w',zipfile.ZIP_DEFLATED) as z:
 for p in sorted(OUT.rglob('*')):
  if p.is_file() and p.suffix!='.zip':z.write(p,p.relative_to(OUT))
print(json.dumps({'documents':len(DOCS),'modules':6,'requirements':len(requirements),'uat_cases':len(uat),'field_rows':len(fieldrows),'output':str(OUT)},ensure_ascii=False))

# Bản 1.0 là tài liệu lưu trữ. Bản khảo sát BA hiện hành: ../v1.2-khao-sat/tools/build_documents.py.
from pathlib import Path
import json,csv,re,hashlib,collections,html,zipfile,datetime
from xml.sax.saxutils import escape
ROOT=Path(__file__).resolve().parents[3]; OUT=ROOT/'docs/brd-b2b-ev'; DOWN=Path('/home/tts/Downloads')
DOCS=[]
def write(name,title,body):
 text=f'# {title}\n\nPhiên bản: 1.0 · Ngày: 22/10/2026 · Trạng thái: Dự thảo đầy đủ để thẩm định nghiệp vụ\n\n'+body.strip()+'\n'
 (OUT/name).write_text(text); DOCS.append((name,title,text)); return text
def table(headers,rows):
 return '| '+' | '.join(headers)+' |\n| '+' | '.join(['---']*len(headers))+' |\n'+''.join('| '+' | '.join(str(x).replace('|',' / ').replace('\n',' ') for x in r)+' |\n' for r in rows)
# Profiling contains aggregates only; never copy personal or encrypted values.
profiles=[]; fields=[]; datasets={}; rawcounts=collections.Counter(); rawkeys={}
for folder in ['datauat','telemetry_sample (2)']:
 for p in sorted((DOWN/folder).rglob('*.json*')):
  if p.suffix=='.jsonl':
   n=0
   for line in p.open():
    row=json.loads(line); n+=1; typ=row['message_type'];rawcounts[typ]+=1
    for k,v in row['payload'].items(): rawkeys.setdefault((typ,k),[]).append(v)
   profiles.append([folder+'/'+str(p.relative_to(DOWN/folder)),n,hashlib.sha256(p.read_bytes()).hexdigest()]);continue
  data=json.loads(p.read_text());profiles.append([folder+'/'+str(p.relative_to(DOWN/folder)),len(data) if isinstance(data,list) else 'object',hashlib.sha256(p.read_bytes()).hexdigest()])
  if not isinstance(data,list):continue
  entity=p.stem.replace('b2b_portal_','');datasets[entity]=data
  for key in sorted(set().union(*(r.keys() for r in data))):
   vals=[r.get(key) for r in data]; non=[x for x in vals if x is not None];types=','.join(sorted({type(x).__name__ for x in non})) or 'chưa suy được (toàn NULL)'
   enums=''
   if any(q in key for q in ['status','state','mode','quality','role','country_code','source_tag','product_type']):
    unique=sorted({str(x) for x in non});enums=', '.join(unique) if len(unique)<=25 else f'{len(unique)} giá trị'
   fields.append([entity,key,types,len(data),len(vals)-len(non),round((len(vals)-len(non))/len(data)*100,2) if data else 0,enums,folder+'/'+p.name])
(OUT/'source_manifest.json').write_text(json.dumps({'generated_at':'2026-10-22','sources':profiles,'raw_message_counts':rawcounts},ensure_ascii=False,indent=2))
write('01_BRD_Tong_The.md','BRD tổng thể — Nền tảng B2B quản lý đội xe điện',r'''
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
''')
# Each module has module-specific conditions and measurable acceptance.
modules=[
('ORG','Tổ chức và cây tenant','G0/G1','HT: dim/report; ĐX: quản trị tác nghiệp','Quản trị tổ chức','Có organization và country hợp lệ','Tạo node → chọn cha → cấp mã/path → gán tổ chức → kích hoạt','Không tạo vòng cây; sửa cha/path không được làm sai quyền và lịch sử; node gốc theo country','Node đang có xe/quyền không xóa cứng; điều chuyển cây phải đánh giá replay lịch sử','organization_id,tenant_id,parent_tenant_id,tenant_path,country_code,org_unit_type','Node con chỉ xuất hiện đúng scope; sửa path có kế hoạch chuyển đổi và đối soát lịch sử','identity.tenant; rpt.dim_tenant; decision 006'),
('IAM','Tài khoản, vai trò và phân quyền','G0/G1','HT: đọc grant và permission; ĐX: SSO/quản trị UI','Quản trị bảo mật','Danh tính được xác thực; người cấp có quyền quản trị','Tạo tài khoản → membership → gán role/scope/thời hạn → kiểm tra quyền → thu hồi','DENY thắng ALLOW; scope client chỉ thu hẹp; không lộ credential vận hành','Thu hồi giữa hai lần đọc phải có hiệu lực ở request tiếp theo; không cho tự nâng quyền','user_account_id,role_id,permission_code,scope_mode,scope_path,effective_from,effective_until','401 thiếu token; 403 vượt scope; SELF_ONLY không thấy con; xuất CSV cùng quyền','shared ReportAccessService, PermissionChecker; authz.*'),
('VEH','Hồ sơ xe và vòng đời','G1','DL/HT: schema và report; ĐX: CRUD nghiệp vụ','Quản lý đội xe','Tổ chức tồn tại; nguồn master được xác định','Tiếp nhận xe → kiểm tra ID/VIN → ghi model/biển số/chủ sở hữu → kích hoạt → điều chuyển/bảo dưỡng/ngừng','ID ổn định; giữ riêng owner/holder/manager; trạng thái OPERATIONAL/MAINTENANCE/RETIRED','VIN ngắn legacy đưa hàng đợi kiểm tra; không xóa lịch sử khi nguồn xóa/tạo lại','vehicle.id,vin,license_plate,model_code,product_type,status,lock_state,battery_serials','Bộ lọc trả đúng xe; thay đổi trạng thái có actor/lý do; replay không nhân bản xe','biz.vehicle; vehicle.state.changed; VehicleRecreateIntegrationTest'),
('DRV','Tài xế và hồ sơ hiệu lực','G1','DL: driver; HT: report driver; ĐX: CRUD','Điều phối','Tổ chức hợp lệ; kiểm tra trùng theo khóa cho phép','Tạo hồ sơ → xác minh liên hệ → cập nhật hiệu lực/status → liên kết tài khoản nếu có','Driver không đồng nghĩa user_account; phone_encrypted và phone_hash không hiển thị trực tiếp','Không có user_account_id vẫn cho phân công theo driver_id; giấy phép lái xe là trường bổ sung','driver.id,full_name,status,active,effective_from,effective_until,branch_path,user_account_id','Tài xế không tài khoản vẫn tra được phân công; người không có quyền không thấy PII','biz.driver; datauat driver'),
('ASN','Phân công và bàn giao xe','G1','DL: asset_assignment; ĐX: lệnh nghiệp vụ','Điều phối và tài xế','Xe và tài xế trong phạm vi; đủ điều kiện khai thác','Chọn xe/tài xế → kiểm tra thời gian → tạo giao xe → nhận xe → trả/thu hồi → chốt km/SOC/tình trạng','ĐX: tối đa một master DRIVER trong khoảng [from,to); kiểm tra xung đột atomic; giao xe MAINTENANCE/RETIRED bị chặn','Hai người giao đồng thời chỉ một lệnh thành công; trả xe thiếu ODO chuyển chờ bổ sung, không điền 0','vehicle_id,driver_id,role,master,effective_from,effective_until,handover_id','Không có hai master DRIVER chồng thời gian; lưu đủ người giao/nhận và chứng cứ','biz.asset_assignment; biz.assignment_batch/line'),
('TEL','Tiếp nhận telemetry và quản lý thiết bị','G0/G1','HT: pipeline; DL: raw/device map; ĐX: adapter nguồn thực','Vận hành dữ liệu','Có mapping thiết bị–xe theo thời gian và hợp đồng bản tin','Nhận bản tin → kiểm tra schema/thời gian → map thiết bị → chuẩn hóa đơn vị → lưu → build ngày','Giữ occurred/received riêng; không map IMEI bằng biển số; duplicate không nhân bản metric','Thiết bị chưa map đưa quarantine; map ngoài hiệu lực không gán xe hiện tại cho bản tin cũ','message_type,received_at,payload.timestamp,imei,vehicle_id,mapping_effective_from','18.720 bản tin mẫu phân loại đúng; không lẫn dữ liệu xe khi đổi thiết bị','telemetry_sample raw; ops.ingest_event; telemetry.*'),
('BAT','Pin, sức khỏe và cảnh báo','G0/G1','HT: telemetry report; DL: latest battery; ĐX: vòng đời pin','Quản lý đội xe / kỹ thuật viên','Có dữ liệu hợp lệ, thiết bị và đơn vị đo','Xem SOC/SOH/nhiệt/chu kỳ → kiểm tra độ mới → xem cảnh báo → tạo issue khi cần','SOH <80%; nhiệt >55°C theo query hiện có; ngưỡng kinh doanh cần duyệt theo loại pin; không coi null là bình thường','Bảng latest không cung cấp lịch sử SOH trước 02/10; stale phải hiện recorded_at','soc_pct,soh_pct,charge_cycles,cell_temp_max_c,recorded_at,battery_serials','80,0 không cảnh báo SOH; 79,9 có; 55,0 không vượt nhiệt, 55,1 có','TelemetryDay contract; biz.vehicle_battery_telemetry'),
('TRP','Chuyến đi, vị trí và quãng đường','G1','DL: trip/odometer; HT: daily metrics; ĐX: bản đồ tác nghiệp','Điều phối / phân tích','Xe trong scope; thời gian và ODO đã chuẩn hóa','Xem xe/ngày → xem chuyến → tra bản đồ → xem ODO → xử lý thiếu/không hợp lệ','Chuyến qua đêm tính trip_count theo ngày bắt đầu; km theo ODO ngày; giữ nguồn đo riêng','ODO cuối nhỏ hơn đầu: delta null và INVALID_READING; không cộng quãng đường âm','trip.id,started_at,ended_at,distance_km,duration_seconds,data_quality,delta_km','Chuyến 26→27/09 đếm một lần vào 26; km hai ngày không cộng trùng','biz.trip; biz.odometer_daily; sample README'),
('RPT','Báo cáo đội xe, tổ chức và telemetry','G0','HT','Quản lý / phân tích','Được cấp quyền đọc; chọn ngày và scope','Chọn ngày/scope → xem KPI → drill-down → kiểm tra watermark → xuất theo quyền','Không cộng ancestor với descendant; active_rate 0–1; tỷ lệ phần trăm phải theo từng endpoint','Không có dữ liệu khác tổng bằng 0; source RUNNING có rebuilding hoặc 503 theo contract','snapshot_date,scope_path,total_vehicles,active_rate,revision,data_as_of','Tổng xe bằng tổng 3 trạng thái và assigned+unassigned; Fleet=Telemetry denominator','rpt.*; /reports/*; /telemetry/*'),
('OPS','Ca lỗi vận hành và Action List','G0','HT','On-call / vận hành CNTT','Có scope đọc và report:error-case:write cho lệnh ghi','Lọc ca → nhận xử lý → IN_PROGRESS → ghi kết quả → RESOLVED/WONT_FIX; occurrence mới có thể reopen','Idempotency-Key UUID; actor từ server; audit/command/ledger commit atomic; case NULL tenant không cho ghi','Sai chuyển trạng thái/key reuse khác body trả 409; retry cùng lệnh không thêm audit','case_id,fingerprint,severity,status,assignee_user_id,due_at,resolution_note','Retry giữ kết quả; thu hồi quyền chặn request mới; rollback không tăng revision','ErrorCaseStatus; /action-list; V20–V26'),
('MON','Giám sát chất lượng dữ liệu và request','G0','HT: query/alerts; thiếu collector request production','Vận hành CNTT','Nguồn request log và job log đáng tin cậy','Theo dõi freshness/error rate/p95 → mở runbook → xử lý → kiểm tra phục hồi','Percentile tính từ raw duration đúng nhóm; TIMEOUT status 0 vẫn là lỗi; lịch SLA theo business calendar','Chưa có writer production request_log: không xem fixture là log thực','bucket_hour,component,route_template,total_requests,error_count,p95_duration_ms','Cửa sổ [from,to) tối đa 31 ngày; percentile không được lấy trung bình các nhóm','/requests/top-errors; /reports/requests/hourly; docs/runbooks'),
('INS','Kiểm tra đầu ca/cuối ca','G1','ĐX, tham khảo PDF BRD-07','Tài xế / quản lý vận hành','Xe được giao; form phiên bản đang hiệu lực','Chọn xe → ghi km/SOC → trả lời từng mục → đính ảnh → ký xác nhận → nộp → tạo issue nếu fail','Mục bắt buộc đủ mới nộp; lưu phiên bản form; fail an toàn chặn xuất xe theo chính sách được duyệt','Mất mạng giữ bản nháp; submit lặp không tạo hai issue; offline đầy đủ thuộc G3','inspection_id,template_version,vehicle_id,answers,submitted_at,signature_ref','Fail mục phanh tạo một issue và trạng thái hạn chế khai thác đã cấu hình','PDF BRD-07; thiết kế mới'),
('ISS','Sự cố kỹ thuật của xe','G1','ĐX; khác error case hệ thống hiện có','Tài xế / quản lý bảo trì','Xe xác định; scope đúng','Báo sự cố → phân loại ảnh hưởng → xác nhận → chỉ định xử lý → liên kết WO → kiểm tra → đóng','Issue gắn vehicle/pin; ghi mức ảnh hưởng khai thác; liên kết alert không tạo trùng theo source key','Issue nghiêm trọng chưa khắc phục không tự đưa xe về OPERATIONAL; đóng cần kết quả','issue_id,vehicle_id,battery_id,priority,safety_impact,source_ref,status','Issue từ inspection/alert có nguồn; đóng WO không tự đóng mọi issue khi chưa xác nhận','PDF BRD-08; thiết kế mới'),
('MNT','Bảo trì định kỳ và nhắc hạn','G1','ĐX','Quản lý bảo trì','Có lịch bảo trì theo model, nguồn ODO đủ tin cậy','Cấu hình hạng mục → gán model/xe → tính đến hạn theo ngày/km → nhắc → lập WO → cập nhật mốc sau hoàn tất','Đến hạn khi đạt một trong các ngưỡng đã bật; không reset mốc bằng lần tạo WO','ODO thiếu phải báo không xác định nhánh km; nhánh ngày vẫn tính; không tự coi chưa đến hạn','plan_id,task_code,interval_days,interval_km,last_completed_at,last_odo_km','Hạn ngày hoặc km đều sinh nhắc; hoàn tất WO mới cập nhật mốc','PDF BRD-09/11; thiết kế mới'),
('WO','Phiếu sửa chữa và lịch sử dịch vụ','G1','ĐX','Quản lý bảo trì / kỹ thuật viên','Issue/nhắc hạn/xe tồn tại; nhà cung cấp được duyệt','Tạo DRAFT → duyệt APPROVED → IN_PROGRESS → ghi công/phụ tùng → hoàn tất COMPLETED → đối soát CLOSED','Chi phí = công + phụ tùng + dịch vụ theo tiền tệ; người duyệt theo hạn mức; một service entry cho một lần hoàn tất','Thiếu công việc/kết quả bắt buộc không hoàn tất; hủy sau xuất kho cần hoàn trả/chứng từ','work_order_id,vehicle_id,issue_id,status,labor_cost,parts_cost,completed_at','Hoàn tất tạo đúng một lịch sử dịch vụ; chi phí không bị cộng lại từ cả WO và service entry','PDF BRD-10/11; thiết kế mới'),
('CHG','Sạc điện và đối soát năng lượng','G2','ĐX; cờ charging hiện có không phải giao dịch sạc','Quản lý năng lượng / kế toán','Nguồn EVSE/CPO hoặc nhập tay được chỉ định; xe/trạm/biểu giá rõ','Mở phiên → ghi start meter/SOC → nhận kết thúc → tính kWh/chi phí → đối soát hóa đơn','Meter kWh cuối >= đầu; chi phí theo biểu giá version và currency; giữ energy from meter khác SOC estimate','Mất bản tin kết thúc để INCOMPLETE; hoàn tiền/điều chỉnh là giao dịch liên kết; không sửa âm thầm phiên settled','session_id,external_session_id,meter_start_kwh,meter_end_kwh,energy_kwh,tariff_version,total_amount','Retry webhook không trùng phiên; sạc qua đêm phân bổ kỳ theo policy; chưa đối soát không ghi là settled','PDF BRD-06; thiết kế EV mới'),
('CST','Chi phí, TCO và phân bổ','G2','ĐX','Kế toán / nhà quản lý','Nguồn chứng từ, tiền tệ và kỳ rõ','Nhận chi phí → phân loại → kiểm trùng → duyệt → phân bổ xe/đơn vị → báo cáo','Không trộn VND/IDR khi chưa quy đổi; tách CAPEX/OPEX; TCO không cộng hai lần WO/expense/invoice','Thiếu km thì cost/km null; missing hóa đơn gắn cờ; bút toán khóa kỳ chỉ điều chỉnh có liên kết','expense_id,cost_type,amount,currency,vehicle_id,posting_date,source_ref','Tổng đối soát theo nguồn; một chứng từ một bút toán hiệu lực; cost/km đúng mẫu số','PDF BRD-15; thiết kế mới'),
('WAR','Bảo hành và sửa chữa nhà cung cấp','G2','DL: warranty fields; ĐX: claim workflow','Quản lý bảo trì','Có điều khoản thời gian/km theo xe hoặc pin','Nạp hợp đồng → kiểm tra hạn → tạo claim → gửi → ghi quyết định → phân bổ chi phí được bồi hoàn','Hết hạn khi vượt điều kiện đã ký; lưu policy_version và exclusion; serial pin đúng hiệu lực','Thiếu ngày/km không khẳng định còn bảo hành; chuyển pin phải giữ lịch sử','warranty_id,asset_id,start_date,end_date,mileage_limit,claim_status','Kiểm biên đúng ngày/km; chi phí được bảo hành không cộng hai lần vào chi phí doanh nghiệp','biz.vehicle warranty_*; PDF BRD-14'),
('INV','Kho phụ tùng và mua hàng','G2','ĐX, triển khai theo nhu cầu','Thủ kho / mua hàng / người duyệt','Kho/part/vendor hợp lệ; phân quyền theo kho và tổ chức','Yêu cầu mua → PO → duyệt → nhận hàng → nhập → xuất WO → hoàn trả/kiểm kê','Không xuất vượt available trừ policy; mọi biến động có journal; PO nhận vượt chỉ khi trong dung sai đã duyệt','Nhận một phần giữ PO mở; hủy WO không xóa journal đã ghi','part_id,warehouse_id,quantity,unit_cost,purchase_order_id,journal_type','Nhập/xuất đồng thời không âm tồn ngoài policy; trace được PO→kho→WO','PDF BRD-12/13; thiết kế mới'),
('INT','Tích hợp, nhập/xuất và đồng bộ','G0/G1/G2','HT: ingest/backfill/export; ĐX: connector nghiệp vụ','Vận hành tích hợp','Có schema/version, khóa định danh, quyền nguồn và sandbox','Nạp file/webhook → validate → preview lỗi → commit theo batch → theo dõi retry/DLQ → đối soát','Idempotent theo nguồn+external_id/version; không đưa token nội bộ vào browser; export theo scope','Unknown field/schema đưa lỗi rõ; poison message cách ly; correction không xóa lịch sử gốc','integration_id,external_id,event_id,schema_version,received_at,job_run_id','File lỗi ghi số dòng/trường; không commit nửa batch nếu chọn atomic; checksum export khớp','/api/v1/events; client-generator; Parquet runners'),
('NTF','Thông báo và tự động hóa','G1/G2','HT: alert nội bộ; ĐX: inbox/kênh ngoài','Quản lý vận hành / quản trị','Có rule active và người nhận được phép xem đối tượng','Trigger → đánh giá scope → gom/dedupe → gửi → retry → xác nhận/đóng','Không gửi token/PII thừa; dedupe theo rule/entity/window; cooldown cấu hình; gửi ngoài cần cấu hình quản trị','Lỗi gửi không rollback giao dịch nghiệp vụ; quá retry vào hàng đợi xử lý','notification_id,rule_id,entity_id,channel,status,attempt_count','Một trigger lặp không spam; người bị thu hồi quyền không xem nội dung đối tượng qua link','PDF BRD-18; ops.alert'),
('POOL','Đặt xe dùng chung và tài sản phụ','G3','ĐX','Điều phối / người đặt','Xe/tài sản đủ điều kiện và lịch dùng chung','Đề nghị thời gian → kiểm tra trùng → duyệt → giao → nhận trả → ghi quá hạn','Không cho reservation confirmed chồng khoảng cùng xe; thiết bị/lốp có mã và lịch gắn riêng','Quá giờ trả cảnh báo và tác động lịch sau; reservation không thay thế biên bản giao xe','reservation_id,vehicle_id,start_at,end_at,actual_return_at,equipment_id,tire_id','Hai booking tranh cùng khung chỉ một confirmed; lịch sử tài sản không mất khi tháo','PDF BRD-02/04'),
('MOB','Tác nghiệp di động và offline','G3','ĐX','Tài xế / kỹ thuật viên','Có identity và giới hạn dữ liệu offline được duyệt','Tải nhiệm vụ → quét QR → làm kiểm tra/báo lỗi → lưu nháp → đồng bộ → xử lý xung đột','Client-generated ID và idempotency; sync recheck quyền; file ảnh có checksum; không cache credential vận hành','Quyền bị thu hồi trước sync: từ chối hoặc quarantine có hướng dẫn; không âm thầm mất biên bản','client_record_id,sync_status,device_id,local_created_at,server_version','Đồng bộ lặp không trùng; xung đột có lựa chọn và audit; dữ liệu cục bộ được bảo vệ','PDF BRD-20; thiết kế mới')]
reqrows=[]; parts=['## 1. Quy ước yêu cầu\n\nMỗi phân hệ có ba yêu cầu: FR-<mã>-01 thực hiện luồng chính; -02 kiểm soát quy tắc/ngoại lệ; -03 tra cứu, bằng chứng và đầu ra. G0 là phạm vi củng cố hiện có; các phần tác nghiệp G1–G3 là thiết kế đề xuất. Must trong giai đoạn không đồng nghĩa có sẵn. Các bản ghi nghiệp vụ bổ sung phải có scope, audit và version như từ điển dữ liệu.\n']
for code,name,phase,status,actor,pre,flow,rules,exc,data,accept,source in modules:
 parts.append(f'## {code}. {name}\n\n'+table(['Thuộc tính','Đặc tả'],[['Giai đoạn / bằng chứng',phase+'; '+status],['Tác nhân',actor],['Tiền điều kiện',pre],['FR-'+code+'-01 — Luồng chính',flow],['FR-'+code+'-02 — Quy tắc / ngoại lệ',rules+'; '+exc],['FR-'+code+'-03 — Dữ liệu / đầu ra',data+'; cung cấp danh sách/chi tiết/lịch sử theo quyền'],['Điều kiện sau', 'Giao dịch thành công lưu đầy đủ dữ liệu và audit; thất bại không để trạng thái ghi dở. Với đọc báo cáo: trả dữ liệu cùng metadata nhất quán.'],['Tiêu chí chấp nhận',accept],['Nguồn',source]])+'\n')
 for i,detail in enumerate([flow,rules+'; '+exc,data],1): reqrows.append([f'FR-{code}-{i:02}',name,phase,'Must trong giai đoạn',status,actor,detail,accept,source])
parts.append('## 25. Liên kết với 20 nhóm trong PDF Fleetio\n\n'+table(['PDF','Phân hệ thiết kế','Điều chỉnh cho xe điện'],[['01','VEH','Phân biệt owner/holder/manager, loại ô tô/xe máy, serial pin'],['02','POOL/BAT','Thiết bị/lốp G3; pin là miền riêng'],['03','DRV/ASN','driver_id khác user_account_id'],['04','POOL','G3, không áp booking lên dữ liệu giao xe hiện có'],['05','TEL/TRP','Chuẩn hóa raw, ODO và định danh thiết bị'],['06','CHG','Ưu tiên sạc điện, kWh và đối soát'],['07','INS','SOC và kiểm tra an toàn xe điện'],['08','ISS/OPS','Tách sự cố xe với error case phần mềm'],['09','MNT','Ngưỡng ngày/km; pin theo chính sách riêng'],['10–11','WO','Phiếu và lịch sử không đếm chi phí trùng'],['12–13','INV','Kho/PO G2'],['14','WAR','Bảo hành xe và pin'],['15','CST','Tiền tệ, TCO, chi phí/km'],['16','RPT/INT','Snapshot, revision, scope và chất lượng'],['17','ORG/IAM','Tenant đa cấp, SELF_ONLY, DENY'],['18','NTF','Alert nội bộ khác thông báo khách hàng'],['19','INT','Nguồn chủ dữ liệu và idempotency'],['20','MOB','Offline G3']]))
write('02_Yeu_Cau_Chuc_Nang.md','Danh mục yêu cầu chức năng chi tiết', '\n'.join(parts))
write('03_Quy_Trinh_Quy_Tac_Va_Phan_Quyen.md','Quy trình, trạng thái, quy tắc và phân quyền',r'''
## 1. Quy trình liên phân hệ

BP-01 Tiếp nhận và đưa xe vào khai thác (G1): Quản lý đối chiếu nguồn master → kiểm tra hồ sơ và tenant → gắn thiết bị/pin có hiệu lực → kiểm tra đủ điều kiện → điều phối giao xe → tài xế kiểm tra/nhận → ghi OPERATIONAL theo nghiệp vụ. Hồ sơ thiếu hoặc lỗi an toàn vào hàng chờ, không tự kích hoạt. Đầu ra: hồ sơ, mapping, phân công, biên bản và audit.

BP-02 Phân công và trả xe (G1): Điều phối chọn xe/tài xế/khung giờ → kiểm tra hiệu lực và xung đột trong transaction → tạo phân công → người nhận xác nhận hiện trạng/ODO/SOC → đóng phân công khi trả → xử lý hư hỏng/phí theo chính sách. Hủy trước nhận khác thu hồi sau nhận. Thay tài xế đóng khoảng cũ và mở khoảng mới; không sửa mất lịch sử.

BP-03 Telemetry đến muộn (G0): Nhận sự kiện có thời gian nghiệp vụ D và received_at D+1 → xác định xe/scope tại D → lưu bản gốc → đánh dấu phạm vi bị ảnh hưởng → rebuild đúng thứ tự có khóa writer → commit dataset/ledger → refresh projection → người dùng đọc phiên bản mới. Rebuild thất bại giữ dữ liệu đã commit trước; job log phản ánh lỗi; không giả dữ liệu mới.

BP-04 Kiểm tra đến sửa chữa (G1): Nộp form fail → issue kỹ thuật → đánh giá an toàn → đưa xe bảo dưỡng khi cần → lập/duyệt WO → xuất phụ tùng/ghi công → nghiệm thu công việc → ghi service history → xác nhận giải quyết issue → quyết định đưa xe về khai thác. Người hoàn tất công việc và người phê duyệt theo hạn mức cần được phân tách khi khách hàng yêu cầu.

BP-05 Bảo trì phòng ngừa (G1): Tính hạn ngày/km theo lần hoàn tất gần nhất → tạo reminder duy nhất cho chu kỳ → điều phối thời gian → WO → thực hiện → nghiệm thu → cập nhật mốc hoàn tất/ODO. Không reset chu kỳ khi chỉ ACK nhắc việc.

BP-06 Sạc và chi phí (G2): Webhook/nhập tay phiên sạc → dedupe → xác định xe, trạm, tariff version → đóng phiên → tính năng lượng từ meter → đối soát với nhà cung cấp → ghi chi phí approved → báo cáo chi phí/km. SOC tăng chỉ dùng kiểm tra hợp lý, không mặc định chuyển thành kWh thanh toán.

BP-07 Ca lỗi hệ thống (G0): Detector nhận occurrence → dedupe event → tạo/tăng case → tính hạn theo severity/lịch tenant → on-call nhận → xử lý → đóng với ghi chú → occurrence mới sau đóng được consumer reopen theo luật. Issue xe và error case là hai đối tượng khác nhau, có thể liên kết nhưng không dùng chung state machine.

BP-08 Điều chuyển tổ chức (G1): Duyệt đơn vị đi/đến → kiểm tra phân công đang mở → chốt thời điểm hiệu lực → đóng quyền/mapping liên quan theo policy → phát event → snapshot phản ánh scope tại ngày → đối soát added/removed hai scope và toàn cây. Xe chuyển nội bộ không tăng tổng toàn quốc.

## 2. Trạng thái và chuyển trạng thái

### 2.1. Trạng thái xe

HT có OPERATIONAL, MAINTENANCE, RETIRED. Chuyển trạng thái tác nghiệp là ĐX: OPERATIONAL→MAINTENANCE khi có bảo dưỡng/sự cố; MAINTENANCE→OPERATIONAL khi nghiệm thu đủ điều kiện; OPERATIONAL/MAINTENANCE→RETIRED khi quyết định thu hồi/ngừng. RETIRED quay lại vận hành cần quyền riêng và lý do. Lock state LOCKED/UNLOCKED/UNKNOWN độc lập status; dữ liệu khóa không phải xác nhận có API điều khiển khóa.

### 2.2. Error case hiện có

NEW/ACKNOWLEDGED/IN_PROGRESS/REOPENED là mở; RESOLVED/WONT_FIX là đóng. Lệnh người dùng không chuyển sang NEW hoặc REOPENED, không sửa case đã đóng sang trạng thái khác; reopen do xử lý occurrence. Trong nhóm mở: cho IN_PROGRESS hoặc trạng thái đóng; ACKNOWLEDGED được phép nếu trạng thái hiện tại khác IN_PROGRESS. Lệnh cùng trạng thái là hợp lệ, nhưng thay đổi assignee/note vẫn có thể là thay đổi thực. No-op và retry không thêm revision/audit. Nguồn: ErrorCaseStatus.java và action-list contract.

### 2.3. Các state machine đề xuất

Issue: OPEN→TRIAGED→IN_PROGRESS→RESOLVED→CLOSED; REOPENED từ RESOLVED/CLOSED nếu kiểm tra không đạt; CANCELLED cần lý do.

WO: DRAFT→APPROVED→IN_PROGRESS→COMPLETED→CLOSED; DRAFT/APPROVED→CANCELLED; đang làm muốn hủy phải đối soát vật tư/chi phí. COMPLETED chỉ xác nhận kỹ thuật; CLOSED xác nhận hồ sơ/chi phí theo policy.

Charging: OPEN→COMPLETED→RECONCILED; OPEN→INCOMPLETE; COMPLETED/INCOMPLETE→DISPUTED; điều chỉnh dùng adjustment liên kết, không sửa mất phiên gốc.

Import: UPLOADED→VALIDATING→READY→COMMITTING→SUCCEEDED; VALIDATING→REJECTED; COMMITTING→FAILED có báo cáo rollback/phần đã commit theo chế độ đã chọn.

## 3. Danh mục quy tắc nghiệp vụ

| Mã | Quy tắc và phạm vi | Bằng chứng / trạng thái |
| --- | --- | --- |
| BR-01 | Ngày báo cáo +07, khoảng [D 00:00,D+1 00:00); không lấy ngày UTC của timestamp làm ngày nghiệp vụ | HT decision 006 |
| BR-02 | Mẫu số Fleet gồm cả OPERATIONAL/MAINTENANCE/RETIRED có trong snapshot ngày | HT / DL |
| BR-03 | total = operational + maintenance + retired = assigned + unassigned | HT |
| BR-04 | active_rate = operational/total, null khi total 0; thang 0–1 | HT |
| BR-05 | Rollup tổ tiên bao gồm con; không cộng hai cấp | HT |
| BR-06 | unassigned_over_7d dùng >7, không dùng >=7; ngày đầu không gán là 0 | HT |
| BR-07 | added/removed là hiệu tập xe trong scope giữa D và D−1/D−7; không có mốc thì null | HT |
| BR-08 | NULL là không biết; 0 là đo/đếm được bằng không; list rỗng khác lỗi nguồn | HT |
| BR-09 | Latest telemetry chọn revision cao nhất trước lọc scope; ngoài scope không fallback bản cũ | HT |
| BR-10 | Quyền đọc và quyền ghi độc lập; actor do server xác định; kiểm tra lại khi retry | HT |
| BR-11 | Replay giữ metric nếu nguồn không đổi; build ledger vẫn có thể tăng sau commit thành công | HT, không gộp hai loại revision |
| BR-12 | Dữ liệu muộn giữ occurred_at, received_at và nguồn; không ghi đè sự kiện gốc | HT/ĐX connector |
| BR-13 | ODO lỗi/thiếu đầu/thiếu cuối không tự tính delta =0 hoặc âm | DL |
| BR-14 | Chuyến qua đêm đếm theo ngày bắt đầu; quãng đường ngày theo ODO | DL, cần chốt sản phẩm |
| BR-15 | SOH <80, nhiệt >55 là ngưỡng query hiện tại; không kết luận tiêu chuẩn an toàn của nhà sản xuất | HT; CXN theo model |
| BR-16 | Chỉ có latest battery không dựng được SOH từng ngày trước đó | DL |
| BR-17 | ID BIGINT giữ nguyên độ chính xác; các ID lớn hơn 2^53−1 phải xử lý chuỗi ở JS/Excel | DL; ĐX hợp đồng client mới |
| BR-18 | Một master DRIVER/xe tại một thời điểm theo khoảng [from,to), kiểm tra atomic | ĐX; đối soát dữ liệu UAT trước áp |
| BR-19 | Phân công tài xế không đòi hỏi user_account_id nếu nghiệp vụ dùng driver_id | DL/ĐX |
| BR-20 | VIN/plate legacy không tự chuẩn hóa làm đổi định danh; biển số có thể null | DL |
| BR-21 | Phiên sạc dùng meter kWh; không suy hóa đơn chỉ từ SOC/charging=true | ĐX |
| BR-22 | Chi phí từ một chứng từ không ghi lặp giữa WO/service/expense | ĐX |
| BR-23 | Tiền tệ khác nhau không cộng trước quy đổi theo ngày/tỷ giá nguồn được duyệt | ĐX |
| BR-24 | Snapshot lịch sử không phụ thuộc FK xe còn tồn tại ở master | HT vehicle snapshot |
| BR-25 | SLA error case P1/P2/P3 mặc định 4/24/72 giờ làm việc; lịch VN T2–T6 09–12 và 13–17, holidays hiện rỗng | HT application.yml; CXN lịch thực tế |
| BR-26 | Cache không chứa quyền; đọc lại grant/version trước dùng cache; Redis lỗi fallback DB | HT |
| BR-27 | Cursor thay scope/filter/version thì hết hiệu lực; HTTP 422 yêu cầu đọc lại | HT |
| BR-28 | Xuất file theo cùng scope, không âm thầm cắt cụt khi vượt cap | HT Action List / ĐX nghiệp vụ mới |
| BR-29 | Ghi nguồn trực tiếp ngoài adapter không tự invalidation ledger; cần quy trình controlled import | HT giới hạn |
| BR-30 | Đổi tenant path có thể làm replay lịch sử thất bại vì dim SCD1; cần temporal mapping trước triển khai điều chuyển cây | HT giới hạn; ĐX khắc phục |

## 4. Ma trận quyền mục tiêu

V=xem, T=tạo/sửa trong phạm vi, D=duyệt/đóng theo hạn mức, C=cấu hình, –=không mặc định. Tất cả là ma trận ĐX cho sản phẩm; grant thực tế do authz quyết định, không tự gán theo tên chức danh.

| Nghiệp vụ | Admin tổ chức | Quản lý xe | Điều phối | Tài xế | Bảo trì | Kế toán | On-call |
| --- | --- | --- | --- | --- | --- | --- | --- |
| Tổ chức/quyền | C | V | – | – | – | – | – |
| Hồ sơ xe | C | T/D | V | V xe giao | V | V phần chi phí | V nếu được cấp |
| Giao/nhận xe | V | D | T | Xác nhận xe giao | V | – | – |
| Telemetry/bản đồ | V | V | V | Xe giao | V | Tổng hợp cho phép | V scope vận hành |
| Kiểm tra/issue | V | D | T | T xe giao | T/D | – | – |
| WO/phụ tùng | V | D theo hạn mức | V | V trạng thái xe giao | T/D | V/đối soát | – |
| Sạc/chi phí | V | V/D | V | Nộp chứng từ xe giao | V | T/D | – |
| Báo cáo/xuất | V theo quyền | V theo scope | V theo scope | Cá nhân được duyệt | V theo scope | V tài chính | V vận hành |
| Case hệ thống | Không tự cấp | – | – | – | – | – | T + permission riêng |
| Replay/backfill | – | – | – | – | – | – | Quyền operator riêng |

Admin tổ chức không mặc định có DB credential hoặc token vận hành. Grafana đọc PostgreSQL trực tiếp: quyền API không tự bảo vệ datasource/dashboard; cần người dùng/datasource/view và kiểm thử cách ly riêng trước cung cấp đa khách hàng.
''')
meaning={
'id':'Khóa định danh bản ghi; giữ nguyên BIGINT, không ép qua floating point','vehicle_id':'ID xe, đối chiếu biz.vehicle.id','driver_id':'ID tài xế, đối chiếu biz.driver.id','organization_id':'ID tổ chức pháp nhân; khác tenant_id','country_code':'Mã quốc gia của dữ liệu','owning_tenant_id':'ID node sở hữu dữ liệu','owning_tenant_path':'Đường dẫn node sở hữu; lọc cây theo cấu trúc ltree','holder_tenant_id':'ID tenant giữ xe theo dữ liệu ODO','holder_tenant_path':'Path tenant giữ xe tại ngày đo','vin':'Số khung/định danh VIN nguồn; có giá trị legacy ngắn','license_plate':'Biển số xe; có thể chưa đăng ký','plate_number':'Biển số được sao chép vào bản ghi nghiệp vụ; đối chiếu license_plate','status':'Trạng thái nghiệp vụ của đúng thực thể; enum thực tế trong cột giá trị','active':'Cờ hiệu lực ở nguồn, không thay thế kiểm tra khoảng thời gian','master':'Phân công chính; phải kết hợp role và khoảng hiệu lực','role':'Vai trò phân công tài sản, ví dụ DRIVER','effective_from':'Bắt đầu hiệu lực; so sánh Instant đã chuẩn hóa','effective_until':'Kết thúc hiệu lực; NULL thường là chưa kết thúc, cần hợp đồng nguồn','created_at':'Thời điểm tạo tại nguồn','updated_at':'Thời điểm cập nhật tại nguồn','created_by':'ID người tạo; không phải tên hiển thị','updated_by':'ID người cập nhật','version':'Phiên bản phục vụ kiểm soát cập nhật đồng thời ở nguồn','full_name':'Tên hiển thị tài xế, dữ liệu cá nhân','first_name':'Phần tên trong hồ sơ nguồn; không tự suy từ full_name','last_name':'Phần họ trong hồ sơ nguồn','email':'Email liên hệ cá nhân; che theo quyền','phone_encrypted':'Điện thoại mã hóa; không xuất trực tiếp, không giải mã trong tài liệu','phone_hash':'Hash số điện thoại để đối chiếu; vẫn hạn chế truy cập','phone_last4':'Bốn số cuối để nhận diện hạn chế; dữ liệu cá nhân','photo_object_key':'Khóa object ảnh; cấp URL có thời hạn qua dịch vụ','user_account_id':'Tài khoản portal liên kết; NULL không có nghĩa không có tài xế','branch_path':'Path chi nhánh tài xế; không mặc định bằng owning path','account_active':'Cờ tài khoản nguồn liên quan','status_reason':'Lý do trạng thái','note':'Ghi chú; tránh nhập bí mật và PII ngoài mục đích','model_code':'Mã model do nguồn cung cấp','model_year':'Năm model','color':'Màu xe','lock_state':'Trạng thái khóa đọc từ nguồn; không phải lệnh khóa','product_name':'Tên dòng sản phẩm','product_version':'Tên phiên bản sản phẩm','product_version_code':'Mã phiên bản sản phẩm','product_type':'Loại sản phẩm nguồn; không tự áp enum nhà sản xuất khác','exterior_color_code':'Mã màu ngoại thất','interior_color':'Tên màu nội thất','interior_color_code':'Mã màu nội thất','owner':'Định danh chủ sở hữu từ nguồn','holder_id':'Định danh người/đơn vị giữ xe nguồn','holder_type':'Mã loại holder; cần từ điển mã nhà cung cấp','manager_id':'Định danh đơn vị/người quản lý','owner_sap_id':'Mã SAP chủ sở hữu','manager_sap_id':'Mã SAP người quản lý','vf_division':'Mã division nguồn; cần danh mục chính thức','showroom':'Tên điểm bán/giao xe','showroom_id':'Mã điểm bán/giao xe','contract_number':'Số hợp đồng; hạn chế truy cập theo mục đích','invoice_number':'Số hóa đơn nguồn','delivery_date':'Thời điểm giao xe; không đồng nghĩa ngày tạo bản ghi','years_of_warranty':'Số năm bảo hành theo nguồn','warranty_start_date':'Ngày bắt đầu bảo hành','warranty_expiration_date':'Ngày hết hạn bảo hành','warranty_mileage':'Giới hạn bảo hành theo km; xác nhận đơn vị nguồn','org_oneid':'Định danh tổ chức ở OneID','sync_status':'Trạng thái đồng bộ hồ sơ nguồn','last_synced_at':'Lần đồng bộ gần nhất, khác thời gian telemetry','battery_serials':'Mảng serial pin; không ép thành một pin duy nhất','battery_serial':'Serial pin đơn legacy; đối chiếu mảng, không chọn tùy ý','sold_at':'Thời điểm bán/chuyển nhượng nguồn','oneprofile_sap_id':'Mã SAP hồ sơ tài xế','oneprofile_one_id':'Định danh OneID tài xế','oneprofile_profile_id':'ID profile OneProfile; giữ kiểu chuỗi định danh','oneprofile_state':'Trạng thái liên kết OneProfile','oneprofile_checked_at':'Thời điểm kiểm tra OneProfile','oneprofile_joined_at':'Thời điểm liên kết phân công ở OneProfile','imei':'IMEI thiết bị dạng chuỗi; không chuyển số mất 0 đầu','device_installed':'Có thiết bị theo mapping; khác đã gửi telemetry','business_date':'Ngày nghiệp vụ UTC+7','start_odo_km':'ODO đầu ngày, km; NULL khi thiếu bản tin hợp lệ','end_odo_km':'ODO cuối ngày, km; không lấy số âm hoặc giả 0','delta_km':'Chênh lệch ODO hợp lệ trong ngày, km','data_status':'Trạng thái chất lượng; enum riêng theo ODO/snapshot','source_tag':'Nhãn nguồn/phiên bản bộ sinh dữ liệu','driver_display':'Tên tài xế tại bản ghi; không dùng làm khóa join','driver_user_id':'ID user tài xế, NULL toàn bộ sample; dùng driver_id khi cần identity nghiệp vụ','started_at':'Bắt đầu chuyến, timestamp có offset','ended_at':'Kết thúc chuyến; NULL nếu chưa đủ dữ liệu','distance_km':'Quãng đường km; ngữ nghĩa theo trip/snapshot','duration_seconds':'Thời lượng chuyến theo giây','start_lat':'Vĩ độ điểm đầu, độ thập phân, −90..90','start_lng':'Kinh độ điểm đầu, độ thập phân, −180..180','end_lat':'Vĩ độ điểm cuối, độ thập phân','end_lng':'Kinh độ điểm cuối, độ thập phân','route_polyline':'Đường đi encoded polyline; tọa độ mẫu giả lập','data_quality':'Chất lượng chuyến đi GOOD/PARTIAL theo sample','soc_pct':'Mức pin khả dụng %, miền 0..100; khác SOH','soh_pct':'Sức khỏe pin %, miền 0..100; NULL không phải pin tốt','charge_cycles':'Số chu kỳ sạc; cần xác nhận định nghĩa equivalent cycle nguồn','pack_voltage_v':'Điện áp pack, V','pack_current_a':'Dòng pack, A; dương=sạc/âm=xả trong bộ mẫu','cell_temp_min_c':'Nhiệt cell nhỏ nhất, °C','cell_temp_max_c':'Nhiệt cell lớn nhất, °C','cell_voltage_min_mv':'Điện áp cell nhỏ nhất, mV','cell_voltage_max_mv':'Điện áp cell lớn nhất, mV','charging':'Cờ đang sạc; không phải một giao dịch thanh toán','charge_state':'Trạng thái sạc hiện tại','charge_mode':'Chế độ sạc nguồn','protection_status':'Mức bảo vệ NORMAL/WARNING/FAULT nguồn','protection_codes':'Danh sách/mã bảo vệ nguồn; giải mã theo firmware','recorded_at':'Thời điểm đo pin; dùng đánh giá freshness','snapshot_date':'Ngày snapshot UTC+7','scope_path':'Node báo cáo đã gồm con theo chế độ quyền','odo_end_km':'ODO cuối ngày projection, km','trip_count':'Số chuyến theo quy tắc ngày bắt đầu','moving_minutes':'Số phút chuyển động; không phải giờ máy','charging_sessions':'Số phiên sạc suy từ dữ liệu mẫu; chưa phải giao dịch EVSE','last_seen_at':'Lần thấy bản tin cuối đến hết ngày báo cáo','silent_hours':'Số giờ từ lần gửi cuối đến cuối ngày; NULL khi chưa từng gửi','soc_pct_last':'SOC cuối ngày nếu có lịch sử thực','soh_pct_last':'SOH cuối ngày; sample chỉ có ngày cuối','vehicles_total':'Số xe mẫu số trong scope/ngày, gồm cả RETIRED','vehicles_reporting':'Số xe có báo tin; phải chọn đúng định nghĩa sample hoặc API','vehicles_silent':'Số xe im lặng theo định nghĩa của nguồn','reporting_rate':'Tỷ lệ báo tin: sample 0–100, API daily 0–1; không dùng lẫn','total_distance_km':'Tổng km hợp lệ, bỏ NULL','avg_distance_km':'Trung bình km trên xe có distance hợp lệ','total_trips':'Tổng chuyến theo phạm vi/ngày','avg_trip_distance_km':'Km trung bình chuyến COMPLETED','vehicles_temp_alert':'Số xe có nhiệt vượt 55°C trong định nghĩa tương ứng'}
personal={'full_name','first_name','last_name','email','phone_encrypted','phone_hash','phone_last4','driver_display','photo_object_key','driver_user_id','user_account_id'}
def rule_for(k):
 if k in ('soc_pct','soh_pct','soc_pct_last','soh_pct_last'):return '0..100 %, giữ NULL; raw phải scale trước kiểm tra'
 if k.endswith('_lat'):return '−90..90 độ; hạn chế theo dõi vị trí'
 if k.endswith('_lng'):return '−180..180 độ; hạn chế theo dõi vị trí'
 if k.endswith('_at') or k in ('effective_from','effective_until'):return 'Timestamp có timezone; lưu Instant; hiển thị +07'
 if k in ('distance_km','delta_km','duration_seconds','charge_cycles'):return 'Không âm; NULL nếu nguồn thiếu/không hợp lệ'
 if k.endswith('_id') or k=='id':return 'Giữ chính xác định danh; FK logic phải đối chiếu nguồn'
 return 'Kiểm tra theo thực thể; không suy NOT NULL/enum DB chỉ từ mẫu'
fieldrows=[]
for e,k,t,n,nul,pct,en,src in fields:
 fieldrows.append([e,k,meaning.get(k,'Thuộc tính nguồn '+k+'; cần chủ dữ liệu xác nhận định nghĩa'),t,'Chưa chốt schema từ sample',f'{nul}/{n} ({pct}%)',en or '—',rule_for(k),'PII/hạn chế' if k in personal or 'lat' in k or 'lng' in k or k=='route_polyline' else 'Nội bộ theo scope',src])
# Explicitly designed extra fields; schema is logical, not a database migration.
new_specs={
'common_record': [('id','UUID/string','Y','Khóa nghiệp vụ bất biến'),('organization_id','BIGINT/string','Y','Tổ chức pháp nhân'),('owning_tenant_id','BIGINT/string','Y','Node quyền dữ liệu'),('owning_tenant_path','ltree/string','Y','Path có lịch sử theo hiệu lực'),('created_at','TIMESTAMPTZ','Y','Thời điểm tạo server'),('created_by','string','Y','Actor xác thực server'),('updated_at','TIMESTAMPTZ','Y','Lần sửa gần nhất'),('updated_by','string','Y','Actor cập nhật'),('version','BIGINT','Y','Optimistic locking; conflict trả 409'),('source_system','string','Y','Nguồn sở hữu bản ghi'),('external_id','string','N','Khóa ở nguồn; unique cùng source_system khi có'),('deleted_at','TIMESTAMPTZ','N','Xóa mềm; không xóa audit')],
'device_assignment':[('device_assignment_id','UUID','Y','Khóa lịch gắn thiết bị'),('vehicle_id','BIGINT/string','Y','Xe được gắn'),('imei','string(15)','Y','Giữ dạng text; validate theo protocol'),('battery_serial','string','N','Pin nếu thiết bị nằm trên pin'),('valid_from','TIMESTAMPTZ','Y','Đầu khoảng [from,to)'),('valid_to','TIMESTAMPTZ','N','Cuối khoảng, NULL đang gắn'),('mapping_source','string','Y','Nguồn chứng minh mapping')],
'battery_asset':[('battery_id','UUID','Y','Khóa vòng đời pin'),('serial_number','string','Y','Serial duy nhất theo nhà sản xuất'),('manufacturer','string','N','Nhà sản xuất'),('model_code','string','Y','Model pin'),('chemistry','string','N','Hóa học theo nhà sản xuất'),('rated_capacity_kwh','decimal(12,3)','N','Năng lượng danh định kWh >0'),('nominal_voltage_v','decimal(10,2)','N','Điện áp danh định V'),('commissioned_at','TIMESTAMPTZ','N','Ngày bắt đầu khai thác'),('lifecycle_status','enum','Y','IN_STOCK/INSTALLED/MAINTENANCE/RETIRED')],
'battery_installation':[('installation_id','UUID','Y','Khóa lần gắn pin'),('battery_id','UUID','Y','Pin được gắn'),('vehicle_id','BIGINT/string','Y','Xe tiếp nhận'),('slot_no','int','Y','Vị trí trên xe >0'),('installed_at','TIMESTAMPTZ','Y','Bắt đầu gắn'),('removed_at','TIMESTAMPTZ','N','Kết thúc gắn; không chồng pin cùng slot'),('odo_at_install_km','decimal(14,3)','N','ODO khi lắp'),('reason','string','Y','Lý do gắn/tháo')],
'handover':[('handover_id','UUID','Y','Biên bản giao/nhận'),('assignment_id','BIGINT/string','Y','Phân công liên quan'),('handover_type','enum','Y','RECEIVE/RETURN/TRANSFER'),('occurred_at','TIMESTAMPTZ','Y','Thời điểm giao thực'),('odo_km','decimal(14,3)','N','NULL yêu cầu lý do thiếu'),('soc_pct','decimal(5,2)','N','0..100'),('condition_note','text','N','Tình trạng tài sản'),('giver_id','string','Y','Người giao'),('receiver_id','string','Y','Người nhận'),('inspection_id','UUID','N','Biên bản kiểm tra'),('signature_ref','string','N','Tham chiếu xác nhận/đối tượng chữ ký')],
'inspection_template':[('template_id','UUID','Y','Khóa biểu mẫu'),('template_version','int','Y','Phiên bản bất biến sau dùng'),('name','string','Y','Tên mẫu'),('vehicle_type','string','Y','Loại xe áp dụng'),('items','JSON array','Y','item_id,label,type,required,fail_rule,safety_critical'),('active_from','TIMESTAMPTZ','Y','Hiệu lực mẫu')],
'inspection_submission':[('inspection_id','UUID','Y','Khóa phiếu'),('template_id','UUID','Y','Biểu mẫu'),('template_version','int','Y','Phiên bản dùng khi nộp'),('vehicle_id','BIGINT/string','Y','Xe được kiểm tra'),('assignment_id','BIGINT/string','N','Phân công liên quan'),('submitted_by','string','Y','Actor thực hiện'),('submitted_at','TIMESTAMPTZ','Y','Thời gian nộp server'),('answers','JSON array','Y','item_id,result,value,note,attachment_ids; phải đáp ứng template'),('result','enum','Y','PASS/FAIL/REQUIRES_REVIEW'),('client_record_id','UUID','N','Dedupe bản nháp mobile')],
'vehicle_issue':[('issue_id','UUID','Y','Khóa sự cố xe'),('vehicle_id','BIGINT/string','Y','Xe có sự cố'),('battery_id','UUID','N','Pin nếu liên quan'),('source_type','enum','Y','MANUAL/INSPECTION/TELEMETRY'),('source_ref','string','N','Định danh nguồn chống trùng'),('priority','enum','Y','CRITICAL/HIGH/MEDIUM/LOW; khác P1–P3 error case'),('safety_impact','enum','Y','BLOCK_OPERATION/RESTRICTED/NONE/UNKNOWN'),('description','text','Y','Mô tả sự cố'),('status','enum','Y','OPEN/TRIAGED/IN_PROGRESS/RESOLVED/CLOSED/REOPENED/CANCELLED'),('assignee_id','string','N','Người xử lý'),('resolved_at','TIMESTAMPTZ','N','Lúc giải quyết'),('resolution_note','text','N','Bắt buộc khi giải quyết/đóng')],
'maintenance_plan':[('plan_id','UUID','Y','Khóa kế hoạch'),('task_code','string','Y','Mã công việc'),('vehicle_id','BIGINT/string','N','Xe cụ thể hoặc gán theo model'),('model_code','string','N','Ít nhất vehicle hoặc model'),('interval_days','int','N','>0 nếu bật nhánh ngày'),('interval_km','decimal(14,3)','N','>0 nếu bật nhánh km'),('last_completed_at','TIMESTAMPTZ','N','Lần hoàn tất gần nhất'),('last_odo_km','decimal(14,3)','N','ODO mốc'),('next_due_date','date','N','Mốc ngày tính'),('next_due_odo_km','decimal(14,3)','N','Mốc km tính')],
'work_order':[('work_order_id','UUID','Y','Khóa WO'),('work_order_no','string','Y','Mã hiển thị duy nhất/tổ chức'),('vehicle_id','BIGINT/string','Y','Xe sửa chữa'),('issue_ids','UUID array','N','Các sự cố xử lý'),('status','enum','Y','DRAFT/APPROVED/IN_PROGRESS/COMPLETED/CLOSED/CANCELLED'),('vendor_id','UUID','N','Xưởng/nhà cung cấp'),('scheduled_at','TIMESTAMPTZ','N','Lịch hẹn'),('completed_at','TIMESTAMPTZ','N','Khi hoàn tất'),('odo_km','decimal(14,3)','N','ODO lúc sửa'),('currency','char(3)','Y','ISO currency; chưa cộng chéo tiền'),('labor_cost','decimal(18,2)','Y','>=0, tổng line công'),('parts_cost','decimal(18,2)','Y','>=0, tổng line vật tư'),('service_cost','decimal(18,2)','Y','>=0, dịch vụ khác'),('approved_by','string','N','Actor duyệt theo hạn mức'),('completion_note','text','N','Bắt buộc khi COMPLETED')],
'work_order_line':[('line_id','UUID','Y','Khóa dòng WO'),('work_order_id','UUID','Y','WO cha'),('line_type','enum','Y','LABOR/PART/SERVICE'),('item_id','UUID/string','N','Part/task/service nguồn'),('description','string','Y','Diễn giải dòng'),('quantity','decimal(14,3)','Y','>0'),('unit','string','Y','Giờ/cái/dịch vụ'),('unit_price','decimal(18,2)','Y','>=0'),('line_amount','decimal(18,2)','Y','quantity × unit_price theo quy tắc rounding'),('inventory_journal_id','UUID','N','Nếu xuất vật tư')],
'charging_station':[('station_id','UUID','Y','Khóa trạm'),('external_station_id','string','N','Mã nhà cung cấp'),('operator_id','UUID','Y','Nhà vận hành'),('name','string','Y','Tên trạm'),('location','JSON','N','lat,lng,address'),('timezone','string','Y','Múi giờ trạm'),('connector_types','string array','N','Chuẩn đầu nối'),('rated_power_kw','decimal(12,3)','N','Công suất danh định >0')],
'charging_session':[('session_id','UUID','Y','Khóa phiên'),('external_session_id','string','N','Unique cùng integration/source'),('vehicle_id','BIGINT/string','Y','Xe sạc'),('battery_id','UUID','N','Pin nếu xác định'),('station_id','UUID','N','NULL nếu nhập tay sạc tại nhà kèm lý do'),('connector_id','string','N','Đầu sạc'),('started_at','TIMESTAMPTZ','Y','Lúc bắt đầu'),('ended_at','TIMESTAMPTZ','N','Lúc kết thúc'),('soc_start_pct','decimal(5,2)','N','0..100'),('soc_end_pct','decimal(5,2)','N','0..100'),('meter_start_kwh','decimal(16,3)','N','Meter tuyệt đối đầu phiên'),('meter_end_kwh','decimal(16,3)','N','Meter tuyệt đối cuối phiên'),('energy_kwh','decimal(14,3)','N','Chênh meter hợp lệ, không suy từ SOC'),('energy_source','enum','Y','EVSE_METER/INVOICE/MANUAL/ESTIMATED'),('tariff_version','string','N','Biểu giá bất biến'),('total_amount','decimal(18,2)','N','Tổng tiền theo chứng từ/biểu giá'),('currency','char(3)','N','Bắt buộc nếu có tiền'),('status','enum','Y','OPEN/COMPLETED/INCOMPLETE/RECONCILED/DISPUTED'),('invoice_ref','string','N','Chứng từ đối soát')],
'expense_entry':[('expense_id','UUID','Y','Khóa chi phí'),('vehicle_id','BIGINT/string','N','Xe phân bổ; hoặc cấp tổ chức'),('cost_type','enum','Y','CHARGING/MAINTENANCE/INSURANCE/ACQUISITION/OTHER'),('posting_date','date','Y','Ngày ghi sổ'),('service_date','date','Y','Ngày phát sinh'),('amount','decimal(18,2)','Y','>=0, điều chỉnh qua entry liên kết'),('currency','char(3)','Y','Mã tiền tệ'),('tax_amount','decimal(18,2)','N','Thuế tách riêng'),('source_ref','string','Y','Khóa chứng từ chống trùng'),('source_type','enum','Y','WO/CHARGING/INVOICE/MANUAL'),('status','enum','Y','DRAFT/APPROVED/POSTED/REVERSED'),('reverses_entry_id','UUID','N','Bút toán điều chỉnh/đảo'),('exchange_rate_ref','string','N','Nguồn/ngày tỷ giá nếu quy đổi')],
'warranty_claim':[('claim_id','UUID','Y','Khóa yêu cầu bảo hành'),('asset_type','enum','Y','VEHICLE/BATTERY/PART'),('asset_id','string','Y','Định danh tài sản'),('policy_ref','string','Y','Phiên bản điều khoản'),('claimed_at','TIMESTAMPTZ','Y','Ngày yêu cầu'),('odo_km','decimal(14,3)','N','ODO khi yêu cầu'),('status','enum','Y','DRAFT/SUBMITTED/APPROVED/REJECTED/SETTLED'),('covered_amount','decimal(18,2)','N','Chi phí được bảo hành'),('currency','char(3)','N','Bắt buộc khi có amount'),('decision_note','text','N','Lý do duyệt/từ chối')],
'inventory_journal':[('journal_id','UUID','Y','Khóa biến động bất biến'),('part_id','UUID','Y','Mã phụ tùng'),('warehouse_id','UUID','Y','Kho'),('journal_type','enum','Y','RECEIPT/ISSUE/RETURN/ADJUSTMENT/TRANSFER'),('quantity_delta','decimal(14,3)','Y','Có dấu theo loại chứng từ'),('unit_cost','decimal(18,2)','N','Giá vốn theo policy'),('currency','char(3)','N','Mã tiền tệ'),('source_ref','string','Y','PO/WO/kiểm kê'),('occurred_at','TIMESTAMPTZ','Y','Thời điểm phát sinh'),('reason','text','N','Bắt buộc khi điều chỉnh')],
'purchase_order':[('purchase_order_id','UUID','Y','Khóa PO'),('vendor_id','UUID','Y','Nhà cung cấp'),('status','enum','Y','DRAFT/APPROVED/PART_RECEIVED/RECEIVED/CLOSED/CANCELLED'),('currency','char(3)','Y','Mã tiền tệ'),('ordered_at','TIMESTAMPTZ','N','Ngày đặt'),('expected_at','TIMESTAMPTZ','N','Ngày hẹn'),('approved_by','string','N','Người duyệt'),('lines','JSON array','Y','part_id,ordered_qty,received_qty,unit_price; dung sai nhận hàng cần duyệt')],
'notification':[('notification_id','UUID','Y','Khóa thông báo'),('rule_id','string','Y','Rule version'),('entity_type','string','Y','Loại đối tượng'),('entity_id','string','Y','Đối tượng đích'),('recipient_id','string','Y','Người nhận có quyền'),('channel','enum','Y','IN_APP/EMAIL/SMS/WEBHOOK; cấu hình theo giai đoạn'),('dedupe_key','string','Y','Chống gửi trùng theo cửa sổ'),('status','enum','Y','PENDING/SENT/FAILED/ACKNOWLEDGED'),('attempt_count','int','Y','>=0'),('next_retry_at','TIMESTAMPTZ','N','Backoff retry')],
'reservation':[('reservation_id','UUID','Y','Khóa đặt xe'),('vehicle_id','BIGINT/string','Y','Xe đặt'),('requester_id','string','Y','Người đề nghị'),('start_at','TIMESTAMPTZ','Y','Bắt đầu dự kiến'),('end_at','TIMESTAMPTZ','Y','>start_at'),('actual_return_at','TIMESTAMPTZ','N','Lúc trả thực'),('status','enum','Y','REQUESTED/CONFIRMED/CHECKED_OUT/RETURNED/CANCELLED'),('purpose','string','Y','Mục đích sử dụng')],
'attachment':[('attachment_id','UUID','Y','Khóa đính kèm'),('object_key','string','Y','Khóa storage, không phải public URL'),('entity_type','string','Y','Loại bản ghi cha'),('entity_id','string','Y','Bản ghi cha'),('mime_type','string','Y','Danh sách MIME cho phép'),('size_bytes','BIGINT','Y','Cap theo policy CXN'),('sha256','char(64)','Y','Toàn vẹn file'),('scan_status','enum','Y','PENDING/CLEAN/REJECTED'),('uploaded_by','string','Y','Actor'),('retention_until','TIMESTAMPTZ','N','Theo mục đích và chính sách được duyệt')]
}
newrows=[]
for e,spec in new_specs.items():
 for k,t,required,desc in spec:newrows.append([e,k,t,required,desc,'ĐX, '+('dùng chung' if e=='common_record' else 'kế thừa common_record nếu là aggregate; bảng con theo khóa cha')])
body='''## 1. Hướng dẫn đọc và quy ước\n\nPhụ lục A liệt kê mọi field xuất hiện trong các mảng JSON đã cung cấp, bao gồm toàn bộ ground truth. Kiểu là kiểu quan sát trong JSON, KHÔNG phải DDL. Số NULL là kết quả khảo sát, KHÔNG chứng minh trường tùy chọn hoặc bắt buộc. Field toàn NULL cần đối chiếu schema/contract. Không đưa dữ liệu cá nhân, ciphertext hoặc danh sách định danh thật vào ví dụ.\n\nPhụ lục B là mô hình trường bổ sung cho sản phẩm, Y=bắt buộc, N=có điều kiện/tùy chọn theo mô tả. Các aggregate mới kế thừa common_record; bảng line/journal phải liên kết parent và kế thừa scope của parent, không tin scope client. Decimal quy định ở đây là thiết kế logical; cần kiểm tra độ lớn tiền/km thực tế trước DDL.\n\nID lớn giữ dưới dạng text khi nhập Excel và khi client JS có nguy cơ mất chính xác; API hiện có vẫn có thể trả JSON number. Chuyển API sang chuỗi phải version/migration contract, không mô tả là hiện trạng. Timestamp có offset được chuẩn hóa UTC; ngày nghiệp vụ là DATE UTC+7.\n\n## 2. Quan hệ dữ liệu\n\n```mermaid\nerDiagram\n ORGANIZATION ||--o{ TENANT : contains\n TENANT ||--o{ VEHICLE : owns\n VEHICLE ||--o{ ASSET_ASSIGNMENT : assigned\n DRIVER ||--o{ ASSET_ASSIGNMENT : receives\n VEHICLE ||--o{ DEVICE_ASSIGNMENT : maps\n VEHICLE ||--o{ BATTERY_INSTALLATION : installs\n BATTERY_ASSET ||--o{ BATTERY_INSTALLATION : moves\n VEHICLE ||--o{ TRIP : runs\n VEHICLE ||--o{ ODOMETER_DAILY : measures\n VEHICLE ||--o{ TELEMETRY_SNAPSHOT : reports\n VEHICLE ||--o{ INSPECTION_SUBMISSION : checked\n VEHICLE ||--o{ VEHICLE_ISSUE : has\n VEHICLE ||--o{ WORK_ORDER : repaired\n WORK_ORDER ||--o{ WORK_ORDER_LINE : includes\n VEHICLE ||--o{ CHARGING_SESSION : charges\n VEHICLE ||--o{ EXPENSE_ENTRY : incurs\n```\n\nCác quan hệ mô tả nghiệp vụ; không đồng nghĩa toàn bộ bảng đã tồn tại. Vehicle/driver history không xóa theo master. user_account liên kết tùy chọn với driver. battery_serials là nhiều pin, cần installation lịch sử khi vận hành thay/đổi pin. Mapping thiết bị hiện tại trong sample chưa có valid_from/valid_to nên không đủ tự tái tạo lịch gắn.\n\n## 3. A — Từ điển trường quan sát từ dữ liệu\n\n'''
for entity in sorted(datasets):
 body+='\n### '+entity+'\n\n'+table(['Thực thể','Field','Ý nghĩa','Kiểu JSON quan sát','Bắt buộc schema','NULL quan sát','Enum quan sát','Kiểm tra/đơn vị','Phân loại','Nguồn'],[r for r in fieldrows if r[0]==entity])
body+='\n## 4. B — Các trường dữ liệu bổ sung được thiết kế\n\n'
for entity in new_specs:body+='\n### '+entity+' — ĐX\n\n'+table(['Thực thể','Field','Kiểu logic','Bắt buộc Y/N','Định nghĩa / kiểm tra','Trạng thái'],[r for r in newrows if r[0]==entity])
body+='\n## 5. C — Schema báo cáo và lineage đã có\n\nHai phụ lục 04A và 04B sao lưu từ điển J1/J2 của project theo đúng phạm vi phiên bản nguồn. Chúng mô tả kiểu SQL, nullable, grain, khóa, lineage và công thức. Không tự coi bản J1 sau V18 là schema cuối V27. Những bổ sung mới hơn như ledger, materialized projection và contract HTTP được trình bày ở tài liệu 05 và 07. Khi triển khai đối chiếu cả migration V19–V27, không chạy lại migration cũ hoặc tạo DDL từ kiểu JSON suy luận.\n'
write('04_Tu_Dien_Du_Lieu.md','Từ điển dữ liệu nguồn và mô hình trường bổ sung',body)
for filename,title,source in [('04A_Phu_Luc_Schema_J1.md','Phụ lục schema J1 — nguyên văn tài liệu nguồn','docs/data-dictionary-j1.md'),('04B_Phu_Luc_Schema_J2.md','Phụ lục schema J2 — nguyên văn tài liệu nguồn','docs/data-dictionary-j2.md')]:
 write(filename,title,'Nguồn: '+source+'. Giữ nguyên nội dung, kể cả giới hạn phiên bản.\n\n'+(ROOT/source).read_text())
veh=datasets['biz_vehicle'];drv=datasets['biz_driver'];asn=datasets['biz_asset_assignment'];vids={x['id'] for x in veh}; dids={x['id'] for x in drv}
findings=[['Số xe / tài xế / phân công',f'{len(veh)} / {len(drv)} / {len(asn)}','Ảnh dữ liệu UAT, không phải capacity production'],['Vehicle status',str(dict(collections.Counter(x['status'] for x in veh))),'Enum quan sát không thay schema'],['Driver status',str(dict(collections.Counter(x['status'] for x in drv))),'Kiểm tra kết hợp active/hiệu lực'],['Assignment không có xe trong file',sum(x['vehicle_id'] not in vids for x in asn),'Thiếu tham chiếu cần đối soát, không tạo xe giả'],['Assignment không có driver trong file',sum(x.get('driver_id') not in dids for x in asn if x.get('driver_id') is not None),'File extract có thể thiếu phạm vi, cần nguồn master'],['ID xe vượt JS safe integer',sum(x['id']>2**53-1 for x in veh),'Client/Excel phải bảo toàn độ chính xác'],['VIN không dài 17 ký tự',sum(len(x.get('vin',''))!=17 for x in veh),'Không tự loại toàn bộ legacy VIN'],['Xe thiếu biển số',sum(x.get('license_plate') is None for x in veh),'Cho phép báo cáo theo ID/VIN'],['Driver không có tài khoản portal',sum(x.get('user_account_id') is None for x in drv),'Không join phân công bắt buộc user_account'],['Vehicle ID trùng',len(veh)-len(vids),'Khóa extract'],['Driver ID trùng',len(drv)-len(dids),'Khóa extract']]
# Compare sample vs API interpretation without conflating them.
snaps=datasets['telemetry_daily_snapshot_expected']; statuscounts=collections.Counter(x['data_status'] for x in snaps)
write('05_KPI_Chat_Luong_Va_Doi_Chieu_Nguon.md','KPI, chất lượng dữ liệu và đối chiếu nguồn', '''## 1. Kết quả khảo sát thực tế\n\n'''+table(['Kiểm tra','Kết quả','Diễn giải'],findings)+ '\n'+table(['Dataset / file','Số bản ghi','SHA-256'],profiles)+ '\nRaw message counts: '+', '.join(f'{k}={v}' for k,v in rawcounts.items())+'.\n\nTrạng thái ground truth snapshot: '+str(dict(statuscounts))+'''. Thư mục mẫu tự mô tả là dữ liệu tự sinh seed 20261009. Ba file UAT là dữ liệu nguồn tham chiếu; không khẳng định sạch, đầy đủ hoặc có thể dùng công khai. Manifest kiểm tra đúng phiên bản file, không xác nhận tính đúng nghiệp vụ.

## 2. Bảng KPI và công thức

| Mã | KPI | Grain / công thức | NULL, đơn vị và giới hạn |
| --- | --- | --- | --- |
| KPI-01 | Tổng xe | ngày, scope; distinct xe trong Fleet snapshot | Gồm 3 trạng thái; không cộng các cấp cây |
| KPI-02 | Active rate | operational_count / total_vehicles | 0–1, 4 số thập phân; mẫu số 0→null |
| KPI-03 | Chưa gán quá 7 ngày | count unassigned_days >7 | Ngày đầu không gán=0 |
| KPI-04 | Added/removed | hiệu tập ID scope ngày D và mốc D−1/D−7 | Thiếu mốc→null; chuyển nội bộ không phải mua/bán |
| KPI-05 | Reporting rate sample | count snapshot OK/PARTIAL / total ×100 | 0–100; làm tròn theo generator |
| KPI-06 | Reporting rate API daily | count snapshot latest được phép đọc / Fleet total | 0–1; gồm cả snapshot status MISSING |
| KPI-07 | Vehicles silent API daily | Fleet total − số có snapshot latest được phép đọc | Không bằng vehicles_missing |
| KPI-08 | Vehicles missing API daily | Không có snapshot được phép hoặc snapshot MISSING | Có thể đồng thời có reporting nếu row MISSING tồn tại |
| KPI-09 | SOH trung bình | avg SOH không null trong scope/ngày | %; không có giá trị→null; nêu số xe có SOH |
| KPI-10 | Cảnh báo SOH / nhiệt | SOH <80; cell_temp_max_c >55 | Ngưỡng hiện tại, cần duyệt theo loại pin |
| KPI-11 | Tổng / trung bình km | sum km hợp lệ; avg trên xe có km hợp lệ | Sample loại phần ODO thiếu/lỗi; không chia tất cả xe |
| KPI-12 | Km trung bình chuyến | sum distance COMPLETED / count COMPLETED | Không lấy avg các avg; thiếu chuyến→null |
| KPI-13 | Error rate request | (CLIENT_ERROR+SERVER_ERROR+TIMEOUT) / mọi request ×100 | Không dùng HTTP 4xx+5xx duy nhất vì timeout có thể status 0 |
| KPI-14 | p50/p95/p99 | percentile_cont của duration_ms thô đúng bucket/component/route | ms; giữ phần lẻ, không trung bình percentile |
| KPI-15 | SLA overdue | case mở và now > due_at theo business calendar | Hạn thiếu→chưa xác định; không tự coi đúng hạn |
| KPI-16 | Năng lượng sạc | Tổng meter_end−meter_start hợp lệ | ĐX, kWh; không lấy SOC thay meter |
| KPI-17 | Hiệu suất năng lượng | 100×năng lượng tiêu thụ kWh / km cùng kỳ | ĐX, kWh/100km; năng lượng mua qua trạm khác năng lượng tiêu thụ |
| KPI-18 | Chi phí/km | Chi phí được duyệt, đúng currency/kỳ / km hợp lệ | ĐX; km=0 hoặc không đủ→null |
| KPI-19 | TCO | Acquisition + chi phí vận hành + bảo trì − thu hồi theo policy | ĐX; phải chốt CAPEX/khấu hao, tránh tính cả mua xe và khấu hao kép |
| KPI-20 | Khả dụng xe | Thời gian đủ điều kiện khai thác / thời gian kế hoạch | ĐX; active_rate hiện có không phải availability theo giờ |

## 3. Xung đột định nghĩa phải kiểm soát

| Chủ đề | Dữ liệu mẫu / tài liệu cũ | Contract hiện tại | Quyết định áp dụng trong BRD |
| --- | --- | --- | --- |
| vehicles_reporting | OK hoặc PARTIAL | /telemetry/daily đếm row latest hợp quyền kể cả MISSING | Giữ hai KPI có nhãn rõ; cần PO chọn định nghĩa nghiệp vụ thống nhất trước dashboard mới |
| reporting_rate | ground truth 0–100 | daily 0–1; legacy reporting_rate_pct 0–100 | Field phải kèm đơn vị theo route, không tự nhân thêm |
| MISSING / STALE / NO_DATA | ODO có 7 trạng thái; snapshot map sang OK/PARTIAL/STALE/MISSING | API giữ trạng thái row; metric NULL không tự thành MISSING | Không dùng một enum chung cho mọi lớp |
| Revision | Sample mô tả revision dữ liệu; latest battery ghi đè | Metric xe, ledger dataset, lifecycle job và MV version là các loại khác nhau | Tách nhãn và nguồn; không so số giữa raw/MV như một sequence |
| data_as_of | frontend cũ từng dùng giờ tạo response | Contract W5 dùng ledger committed_at, là cận dưới commit | generated_at không dùng làm freshness dữ liệu |
| Lịch sử tenant | Sample có HOLDER_CHANGED | dim_tenant hiện SCD1; đổi path có thể phá replay | Cần temporal mapping/đóng băng path lịch sử cho tác nghiệp G1 |
| UI hiện có | frontend.md chứa kế hoạch React cũ đã dừng | Grafana + backend báo cáo | Portal là đề xuất sản phẩm mới |
| Scope request log | hourly rollup cũ toàn hệ thống thiếu tenant | Query scoped đọc ops.request_log raw | Dùng query hiện tại; yêu cầu collector production riêng |

Không sửa ground truth để ép khớp API khi hai định nghĩa khác nhau. Test phải chỉ rõ contract đang nghiệm thu. Quyết định thay định nghĩa cần version API/dashboard và rebaseline UAT.

## 4. Quy tắc chất lượng dữ liệu

DQ-01 Định danh: mọi row nguồn phải có khóa ổn định; kiểm tra duplicate; ID lớn không được float hóa. DQ-02 Tham chiếu: assignment→vehicle/driver, telemetry→mapping→vehicle; thiếu đưa hàng đợi đối soát. DQ-03 Thời gian: parse offset, ended>=started, interval có lý do rõ, timestamp tương lai quá tolerance CXN được quarantine. DQ-04 Đơn vị: raw khác normalized; ghi protocol/schema version. DQ-05 Tính hợp lệ: SOC/SOH 0..100, min<=max, tọa độ hợp lệ, delta ODO không âm. DQ-06 Completeness: không che missing bằng 0, hiển thị mẫu số và số lượng metric hợp lệ. DQ-07 Consistency: mẫu số Fleet/telemetry cùng ngày/scope; status và assignment tổng khớp. DQ-08 Freshness: recorded_at, received_at và data_as_of tách riêng. DQ-09 Traceability: event/run/version/checksum có thể truy vết. DQ-10 Privacy: dữ liệu extract xuất cho UAT phải che PII và giới hạn quyền.

Khi dữ liệu vi phạm: lưu nguyên bản có kiểm soát → phân loại BLOCK/WARN → cách ly nếu không xác định xe/scope/đơn vị → giao owner dữ liệu → correction có reason → rebuild phạm vi bị ảnh hưởng → đối soát và đóng lỗi. Không sửa SQL trực tiếp rồi tiếp tục dùng cache/cursor cũ.

## 5. Quy tắc rebuild và đối soát

Pipeline có khóa writer chung; thứ tự theo phụ thuộc dim→vehicle snapshot→Fleet rollup→telemetry snapshot/rollup→org/user theo runner thực tế. Job cần D−1 mà thiếu phải thất bại theo precondition; không tự điền 0. Replay từ ngày bị ảnh hưởng phải xem cascade D+1 và cửa sổ so D−7, không chỉ refresh màn hình.

Rebuild cùng nguồn không đổi metric nghiệp vụ; ledger có thể tăng mỗi lần build commit. Revision từng xe chỉ tăng khi metric thay đổi. Job RUNNING/FAILED cũng tác động lifecycle token dùng cho cursor. Các bảo đảm này phụ thuộc writer qua adapter/pipeline; sửa raw SQL ngoài đường được theo dõi không nằm trong bảo đảm.
''')
write('06_Dac_Ta_Man_Hinh_Va_Bieu_Mau.md','Đặc tả màn hình và biểu mẫu nghiệp vụ',r'''
## 1. Nguyên tắc trải nghiệm

Các màn hình sau là ĐX cho portal, có thể sử dụng API hiện có ở phần đọc. Grafana hiện có là công cụ demo/report, không coi toàn bộ màn hình đã được triển khai. Người dùng luôn thấy tổ chức đang chọn, ngày nghiệp vụ và độ mới dữ liệu. Bộ lọc scope không cấp quyền. Nhãn % phải xác định thang dữ liệu; 0 hiển thị 0, null hiển thị “Chưa có dữ liệu”. Không render KPI thành 0 chỉ vì tải lỗi. Chuyển filter nhanh phải hủy hoặc bỏ response cũ.

Danh sách có loading/empty/error/retry; lỗi kèm trace ID có thể sao chép. Cursor hết hiệu lực thì thông báo “Dữ liệu đã cập nhật, vui lòng tải lại danh sách” và giữ filter. Thao tác ghi dùng idempotency và khóa version; người dùng thấy conflict và có lựa chọn tải lại, không tự ghi đè. Dữ liệu nhạy cảm chỉ hiển thị theo quyền field và mục đích.

## 2. Danh mục màn hình

| Mã / màn hình | Bộ lọc / đầu vào | Cột / khối hiển thị | Thao tác / kiểm tra |
| --- | --- | --- | --- |
| SCR-01 Tổng quan | Ngày, scope, loại xe nếu backend hỗ trợ | Tổng xe, trạng thái, assigned, unassigned>7, active_rate, reporting, missing, SOH, watermark | Drill-down theo cùng filter; không cộng cha/con; rate theo route |
| SCR-02 Danh sách xe | Ngày/scope/status/model/từ khóa theo API hỗ trợ | ID dạng text, VIN, biển số, model, tenant, driver, status, lock, sync, chất lượng | Xem chi tiết; CRUD/import G1 cần API mới |
| SCR-03 Chi tiết xe | vehicle_id, khoảng thời gian | Hồ sơ, owner/holder/manager, pin, phân công, chuyến, ODO, kiểm tra, WO, chi phí, lịch sử | Tab lịch sử không tự suy từ latest; PII theo quyền |
| SCR-04 Tài xế | scope/status/hiệu lực | driver_id, tên che theo quyền, phone_last4, tài khoản liên kết, xe giao | Tạo/sửa G1; báo trùng và ngoài hiệu lực |
| SCR-05 Giao nhận | xe, tài xế, thời gian, master, ODO/SOC, ảnh | Lịch xe, xung đột, biên bản nhận/trả | Xác nhận atomic; chặn chồng khoảng; thiếu ODO cần lý do |
| SCR-06 Telemetry | ngày/scope/data_status | Reporting theo định nghĩa, silent, missing, SOH, nhiệt, source revisions | List latest revision hợp quyền; báo rebuilding và freshness |
| SCR-07 Pin/thiết bị | serial/IMEI/xe/ngày | SOC, SOH, cycles, V/A, nhiệt, bảo vệ, recorded_at, lịch gắn | Mới nhất và lịch sử tách riêng; mapping G1 có hiệu lực |
| SCR-08 Hành trình/ODO | xe/ngày/khoảng, quality | Trip start/end, km, duration, map, start/end ODO, delta, status | Chuyến chưa hoàn tất có nhãn; tọa độ bị che khi không quyền |
| SCR-09 Kiểm tra | xe được giao, mẫu, ODO/SOC, answers, ảnh | Mục bắt buộc/an toàn, kết quả, người nộp, version mẫu | Lưu nháp, nộp, ký; fail sinh issue một lần |
| SCR-10 Sự cố xe | priority/status/assignee/xe | Nguồn, mô tả, ảnh, safety impact, WO liên kết, hạn xử lý | Tạo, triage, giao việc, giải quyết/đóng có lý do |
| SCR-11 Bảo trì/WO | scope/status/hạn/người xử lý | Hạng mục, hạn ngày/km, WO lines, cost, kết quả | Duyệt theo hạn mức; hoàn tất/đóng; không reset lịch sớm |
| SCR-12 Sạc | kỳ/xe/trạm/status | Thời gian, kWh meter, SOC, tariff, phí, currency, đối soát | Nhập tay có nguồn; webhook dedupe; incomplete/disputed rõ |
| SCR-13 Chi phí | kỳ/scope/xe/loại/currency | Chứng từ, approved cost, TCO, cost/km, đối soát | Duyệt, ghi sổ, reversal; không cộng chéo tiền |
| SCR-14 Action List | scope/status/severity/assignee/component/sort | fingerprint, nguồn, code, count, first/last, due, assignee, resolution | GET/CSV/PATCH hiện có; quyền ghi riêng; key UUID |
| SCR-15 Vận hành dữ liệu | ngày/job/scope | trạng thái job, watermark, run, errors, revision, request rate/p95 | Xem runbook; replay/backfill ở công cụ operator, không lộ token |
| SCR-16 Tổ chức/quyền | country/tree/user/role | cây tenant, membership, grant, DENY/ALLOW, hiệu lực | Tạo/sửa G1; xem trước quyền; audit và review thu hồi |
| SCR-17 Import/export | loại dataset, file/schema/scope | preview, số dòng, lỗi dòng/field, checksum, manifest | Xác nhận commit batch theo mode; reject lỗi, không silent truncate |

## 3. Biểu mẫu bắt buộc

FM-01 Hồ sơ xe: VIN, organization/tenant, model/type, status; biển số nullable; owner/holder/manager riêng; pin hỗ trợ mảng. Nguồn master quyết định field read-only; sửa trường đồng bộ qua service chủ dữ liệu.

FM-02 Giao nhận: vehicle_id, driver_id, effective_from, effective_until nếu có, role, master; actual_received/returned, ODO/SOC, ảnh/ghi chú, xác nhận. Điều phối nhập thời gian có timezone; trả trước nhận bị chặn; bất đồng hiện trạng đưa review.

FM-03 Kiểm tra: template_id/version, xe, phân công, câu trả lời theo item type. Mục fail yêu cầu note/ảnh theo template; chữ ký liên kết bản nộp bất biến. Bản nộp sai phải có correction/version mới.

FM-04 WO: xe, issue/reminder, hạng mục, lịch, technician/vendor, line công/phụ tùng/dịch vụ, currency, kết quả. Duyệt lưu approver/hạn mức; thiếu kết quả không hoàn tất. Chi phí actual khác estimate có trường/line riêng nếu nghiệp vụ yêu cầu.

FM-05 Phiên sạc: xe/pin, nguồn, trạm/connector, start/end, start/end meter kWh, SOC nếu có, tariff version, invoice/currency. Manual thiếu meter cho phép nguồn INVOICE/MANUAL kèm lý do; không tự gán độ chính xác như EVSE_METER.

FM-06 Điều chỉnh dữ liệu: dataset/khóa, field cũ/mới, thời gian nghiệp vụ, lý do, chứng cứ, actor, phạm vi rebuild dự kiến. Chỉ quyền dữ liệu/operator; không cho sửa trực tiếp bảng báo cáo từ màn hình business.

## 4. Thông điệp và lỗi

Thiếu trường: gắn lỗi tại field và giữ dữ liệu đã nhập. Ngoài quyền: từ chối, không cho suy ra metric bị che. Trùng phân công: chỉ rõ xe và khoảng xung đột mà caller có quyền xem. Nguồn không sẵn sàng: 503 có retry; không tự đổi thành empty state. Vượt cap xuất: yêu cầu thu hẹp scope/thời gian, không tải file thiếu dòng. Xử lý null ảnh, null biển số và driver không có user_account là luồng hợp lệ.
''')
write('07_Tich_Hop_API_Va_Phi_Chuc_Nang.md','Tích hợp, API và yêu cầu phi chức năng',r'''
## 1. Danh mục tích hợp và hệ thống chủ dữ liệu

| Nguồn / đích | Dữ liệu | Trạng thái / trách nhiệm |
| --- | --- | --- |
| Identity/authz | organization, tenant, user, membership, role/grant | Schema có; phải xác định dịch vụ chủ dữ liệu, SSO production là ĐX |
| Master xe/OneProfile | xe, tài xế, owner/holder/manager, sync | DL/schema có; không tự suy quyền ghi upstream |
| Thiết bị pin/xe/GPS | Package1, EntireCar1, GPSINFO1 và dữ liệu chuẩn hóa | Raw sample có; adapter production và protocol chính thức cần chốt |
| Nguồn chuyến/ODO | trip, odometer_daily, reading | DL/schema có; phương pháp tính cần version |
| CPO/EVSE | phiên sạc, meter, tariff, hóa đơn | ĐX G2; protocol theo nhà cung cấp, chưa cam kết OCPP/OCPI |
| Kế toán/ERP | chi phí, PO, invoice, đối soát | ĐX G2; xác định mã đối tượng và kỳ khóa |
| Email/SMS/mobile | thông báo | ĐX; cấu hình đầu mối, consent theo chính sách tổ chức |
| Grafana | báo cáo trực tiếp PostgreSQL | HT; kiểm soát datasource riêng, không kế thừa auth API |

## 2. API hiện có theo mã nguồn/contract

| Route | Phương thức | Ngữ nghĩa / giới hạn |
| --- | --- | --- |
| /reports/fleet-overview | GET | Ngày/scope, KPI Fleet, envelope và meta theo controller hiện tại |
| /reports/fleet-trend | GET | Khoảng ngày/scope; phiên bản/projection theo contract |
| /reports/vehicles | GET | Xe theo snapshot, phân trang cursor, scope |
| /reports/org-overview; /reports/users | GET | Tổ chức/user theo quyền và ngày |
| /reports/telemetry-overview | GET | Legacy, reporting_rate_pct 0–100; khác daily |
| /telemetry/daily | GET | date/scope; reporting_rate 0–1; object data |
| /telemetry/vehicles | GET | page_size 1..200, data_status, sort VEHICLE_ID; cursor theo nguồn |
| /reports/error-cases | GET | Legacy list có scope; không thay action-list contract |
| /action-list | GET | scope bắt buộc; filter/sort; page 1..200; revision ledger |
| /action-list/export.csv | GET | Tối đa mặc định 10.000 dòng, 8 MiB; 30s budget; snapshot nhất quán |
| /action-list/{id} | PATCH | Bearer report + permission ghi + Idempotency-Key UUID; actor server |
| /error-cases/{id} | PATCH | API operator riêng với credential vận hành; không đưa ra browser |
| /reports/requests/hourly | GET | [from,to) tối đa 31 ngày; tối đa 1000 dòng |
| /requests/top-errors | GET | Limit 1..100, mặc định 20; denominator mọi request đúng scope |
| /api/v1/events | POST | Ingest theo DTO hiện tại; không khẳng định chấp nhận trực tiếp mọi raw Package1 |
| /internal/jobs/pipeline/replay | POST | Operator, 1..30 ngày theo contract hiện có; shared writer lock |
| /internal/jobs/{job}/backfill | POST | Operator, idempotency/audit/cascade theo job |
| /_meta/freshness; /health* | GET | Sức khỏe dữ liệu/hạ tầng; phân biệt readiness/liveness |

Telemetry Parquet là runner operator hiện có, không phải public HTTP export. Thêm API CRUD master, inspection, issue, WO, charging, expense là ĐX. Tên route đề xuất /api/v1/vehicles, /drivers, /assignments, /inspections, /vehicle-issues, /work-orders, /charging-sessions, /expenses phải được API design review trước dùng; chúng không phải các endpoint đang chạy trong repo này.

HTTP hiện có thường dùng 401 xác thực, 403 quyền, 409 conflict nghiệp vụ/idempotency, 422 validation/cursor và 503 timeout/outage; legacy có trường hợp 400. UI phải theo contract từng route. Error có trace ID, không lộ SQL/stack/token.

## 3. Chuẩn hóa bản tin telemetry

Giữ raw bất biến với message_type, received_at, payload, schema_version và nguồn. payload.timestamp là epoch giây trong sample; không đoán mili giây. Mapping cần device_id/IMEI, vehicle_id, pin và khoảng hiệu lực. GPSINFO1 có cấu trúc batch cần decode theo mẫu/protocol; không giả mọi message có cùng field.

Package1 sample: soc/soh chia 10 ra %; total_voltage chia 10 ra V; min/max_cell_temp chia 10 ra °C; min/max_cell_voltage giữ mV. Generator đặt total_current ở đơn vị 0,1 A; kiểm tra hợp đồng firmware trước production. Điện năng/capacity có scale riêng phải xác nhận, không nhân chung mọi field. Các cờ protection phải giữ mã gốc và firmware version.

Tọa độ độ thập phân; current dương=sạc, âm=xả là giả định mẫu. Không dùng mapping hiện tại để gán lại toàn bộ lịch sử pin tháo/lắp. Không nhận được IMEI/xe thì quarantine, không gán theo tên driver/biển số gần giống.

## 4. Hợp đồng sự kiện đề xuất

Envelope chuẩn mới: event_id, event_type, schema_version, source_system, source_event_id, occurred_at, received_at, aggregate_type/id, tenant reference, payload, correlation_id. event_id/source_event_id chống trùng; payload validate theo version. Event correction tham chiếu event gốc, lý do và thời gian có hiệu lực; không xóa raw. Chữ ký webhook và replay protection theo khả năng nguồn; retry có backoff, cap và DLQ. Không khẳng định ingest DTO hiện tại đã có đủ các trường này.

## 5. Yêu cầu phi chức năng

| Mã | Yêu cầu | Tiêu chí xác minh / trạng thái |
| --- | --- | --- |
| NFR-01 | Cách ly tenant từ query đến export/cache | Test SELF_ONLY/subtree/GLOBAL, tenant gần tên, NULL tenant, revoke, DENY; không rò metric/lineage |
| NFR-02 | Xác thực production | ĐX SSO/OIDC, lifecycle/revocation; token map hiện tại là cơ chế demo/backend, cần quyết định IAM |
| NFR-03 | Bí mật và truyền dữ liệu | ĐX HTTPS, secret store, rotate; không log token/password/ciphertext/PII thừa |
| NFR-04 | Tính nguyên tử và đồng thời | Dữ liệu + audit + idempotency + ledger cùng transaction; race giao xe/WO/stock có test |
| NFR-05 | Chính xác lịch sử | Snapshot/revision và mapping hiệu lực; nêu rõ thuộc tính chỉ có current source |
| NFR-06 | Hiệu năng báo cáo | HT query timeout 5s; không hiểu là SLA p95. ĐX p95<=2s ở workload sẽ chốt; ghi dataset/concurrency/cold-warm |
| NFR-07 | Tải thiết kế | CXN số xe active, message/s, điểm GPS/ngày, người đồng thời, dung lượng ảnh; chưa dùng 168 xe sample làm cam kết |
| NFR-08 | Khả dụng / phục hồi | ĐX availability 99,5%/tháng, RPO 24h, RTO 4h để thảo luận; phải ký và drill backup/restore trước production |
| NFR-09 | Độ mới | HT scheduler mặc định tắt; lịch cấu hình 02:00 +07, watchdog grace 30m và SLA 2h. CXN freshness production theo nguồn |
| NFR-10 | Cache/projection | Redis lỗi fallback; MV chỉ dùng khi vector khớp; không phục vụ revision cũ sau correction |
| NFR-11 | Quan sát vận hành | Log trace ID, run log, alert/runbook, metric request/job; collector request thực là phụ thuộc mở |
| NFR-12 | Xuất dữ liệu | Cùng snapshot quyền/dataset; cap rõ, không truncate; CSV chống formula; Parquet checksum/manifest |
| NFR-13 | Đa quốc gia | DATE nghiệp vụ và timestamp có TZ; config country/currency/unit; hiện trạng báo cáo +07 không mặc định đủ múi giờ từng quốc gia |
| NFR-14 | Lưu trữ và quyền riêng tư | CXN thời hạn telemetry thô/GPS/ảnh/audit/chứng từ theo mục đích; xóa/ẩn/anonymize theo chính sách được duyệt |
| NFR-15 | Khả năng sử dụng | ĐX desktop responsive, nhãn Việt, keyboard/contrast; biểu mẫu không mất dữ liệu khi validation |
| NFR-16 | Tương thích và nâng cấp | Version schema/API; contract tests; migration tăng phiên bản, không sửa V1–V27 đã áp dụng |

Đây là thiết kế nghiệp vụ và kỹ thuật, không đưa ra kết luận tuân thủ pháp lý hoặc tiêu chuẩn an toàn. Các mục có CXN/ĐX là tiêu chí đề xuất để stakeholder ký, không là chứng cứ hệ thống đang đạt.
''')
# Raw field dictionary: explicit scales in the supplied generator, not a production protocol claim.
rawrows=[]
for (typ,k),vals in sorted(rawkeys.items()):
 scale='Chưa xác nhận; theo generator/protocol';unit='mã/giá trị nguồn'
 if k in ['soc','soh']:scale='Chia 10';unit='%'
 elif k in ['total_voltage','charger_voltage']:scale='Chia 10';unit='V'
 elif k in ['total_current','charger_current']:scale='Chia 10';unit='A; dương sạc, âm xả trong sample'
 elif k in ['min_cell_temp','max_cell_temp','charger_temp','mcu_temp','motor_temp']:scale='Chia 10';unit='°C'
 elif k in ['vehicle_speed']:scale='Chia 10';unit='km/h'
 elif k in ['vehicle_trip','vehicle_odo']:scale='Chia 10';unit='km'
 elif k in ['min_cell_voltage','max_cell_voltage']:scale='Giữ nguyên';unit='mV'
 elif k=='timestamp':scale='Epoch giây';unit='UTC Instant; ngày +07 riêng'
 elif k in ['longitude','latitude']:scale='Giữ nguyên';unit='độ thập phân'
 elif k in ['imei','vin']:scale='Giữ chuỗi';unit='định danh; không cast số'
 elif k.startswith(('fault_','scu_','hmi_fail','charger_over','dcdc_')) or k in ['ovp','uvp','occp','odcp','octp','uctp','odtp','udtp','pack_ovp','pack_uvp','external_short_protect','chg_cim','rest_cim','tim']:
  scale='Không scale';unit='Cờ/mức lỗi; cần bảng mã firmware'
 rawrows.append([typ,k,','.join(sorted({type(v).__name__ for v in vals})),scale,unit,'DL: telemetry sample generator; CXN protocol production'])
for key,kind,scale,unit in [('timestamp','int','Epoch giây','UTC Instant'),('longitude','float','Giữ nguyên','độ, −180..180'),('latitude','float','Giữ nguyên','độ, −90..90'),('vehicle_speed','int','Chia 10','km/h')]:
 rawrows.append(['GPSINFO1','points[].'+key,kind,scale,unit,'DL: generator sample; CXN protocol production'])
write('04C_Tu_Dien_Ban_Tin_Tho.md','Từ điển trường bản tin telemetry thô','''## 1. Phạm vi

Mọi field payload xuất hiện ở ba message_type trong 18.720 dòng sample. Hệ số chỉ xác nhận từ generate_telemetry.py đi kèm, không thay thế ICD/protobuf/firmware nhà cung cấp. GPS có trường batch/list; cấu trúc con cần đọc schema nguồn, không ép thành một tọa độ duy nhất. Envelope raw gồm message_type (string bắt buộc), received_at (timestamp bắt buộc), payload (object bắt buộc). Mô hình production bổ sung schema_version, source, trace và quarantine theo tài liệu 07.

## 2. Danh mục

'''+table(['Message','Field','Kiểu JSON','Chuyển đổi sample','Đơn vị / ý nghĩa','Bằng chứng'],rawrows))
# UAT: concrete scenarios plus requirement coverage. Scenarios remain unexecuted.
uat=[]
def case(cid,refs,pre,steps,expected,phase='G0',prio='P1'):
 uat.append([cid,refs,phase,prio,pre,steps,expected,'Chưa thực thi','Response/DB/audit/ảnh; run ID và nguồn fixture'])
for idx,(code,name,phase,status,actor,pre,flow,rules,exc,data,accept,source) in enumerate(modules,1):
 case(f'UAT-{code}-01',f'FR-{code}-01; FR-{code}-02; FR-{code}-03',pre,flow+' → mở lại chi tiết/lịch sử và thử một vi phạm quy tắc',accept+'; đầu ra đúng dữ liệu đã lưu; ngoại lệ bị chặn có thông báo và không ghi dở',phase)
edge=json.loads((DOWN/'telemetry_sample (2)/ground_truth/edge_cases.json').read_text())
edge_expected={
'MISSING_END':'15/09: end_odo_km NULL, delta không giả 0; một chuyến INCOMPLETE; snapshot PARTIAL',
'MISSING_START':'16/09: start_odo_km NULL; không lấy điểm sau 10:15 làm đầu ngày đầy đủ',
'NO_DATA_3D':'17–19/09 không dữ liệu; phân biệt STALE với chưa từng báo; không suy xe không chạy',
'INVALID_READING':'18/09: ODO cuối < đầu; delta NULL, status INVALID_READING; không cộng km âm',
'PARTIAL':'22/09 có gap 12–15h và chuyến INCOMPLETE; giữ nhãn PARTIAL',
'MIDNIGHT_TRIP':'26→27/09: chuyến 23:40–00:25 đếm ngày 26; km theo ODO tách hai ngày',
'LATE_ARRIVAL':'28/09 revision 1 PARTIAL/4 chuyến; sau dữ liệu 29/09 08:10: revision 2 OK/36,0km/5 chuyến; replay không tăng metric revision nếu nguồn không đổi',
'OVERHEAT':'30/09: nhiệt 58,7°C, odtp=1; count cảnh báo theo scope không đếm trùng tổ tiên',
'OVERHEAT_CHARGING_LATEST':'02/10: latest WARNING/OCTP/56,2°C; hiển thị recorded_at và đang sạc đúng nguồn',
'HOLDER_CHANGED':'25/09: chuyển vn.fefefe sang vn.fefefe.mien_trung.ha_tinh; tổng node cha/quốc gia không tăng giả',
'SOH_BELOW_80':'02/10: SOH 78,4 nằm nhóm <80; không dựng lịch sử ngày trước từ latest',
'SOH_BOUNDARY_80_0':'SOH 80,0 không tính vehicles_soh_below_80',
'SOH_BOUNDARY_79_9':'SOH 79,9 có tính vehicles_soh_below_80',
'NEVER_REPORTED':'MISSING, phân biệt device_installed=false; NULL metric không bị thay bằng 0',
'SILENT_FROM':'Từ 25/09 STALE; latest recorded_at còn 24/09; không coi latest stale là tin mới'}
seen=set()
for item in edge['cases']:
 typ=item['case']
 if typ in seen:continue
 seen.add(typ)
 case('UAT-EDGE-'+str(len(seen)).zfill(2),'FR-TEL-02; FR-BAT-02; FR-TRP-02; FR-RPT-02','Fixture edge_cases.json, case '+typ,'Chọn xe theo fixture và ngày '+str(item.get('date'))+'; build/read theo contract nguồn; đối chiếu raw/snapshot',edge_expected[typ])
extra=[
('AUTH-01','FR-IAM-02','Token không có/sai','Gọi GET report và PATCH','401, không lộ dữ liệu'),
('AUTH-02','FR-IAM-02','Grant SELF_ONLY node cha có xe con','Gọi daily/list/export cho node cha','Chỉ xe đúng node, không đọc rollup chứa con'),
('AUTH-03','FR-IAM-02','Có ALLOW và DENY cùng action/scope','Thử PATCH case thuộc scope','403; không ghi audit success/ledger thay đổi'),
('AUTH-04','FR-IAM-02','Đã lấy trang đầu; quyền bị thu hồi','Gọi trang kế và retry PATCH cùng key','403 theo quyền hiện tại, không trả saved data ngoài scope'),
('AUTH-05','FR-TEL-02','Latest telemetry thuộc scope khác; bản cũ trong scope','Gọi list/daily','Che metric/revision/lineage; không fallback bản cũ'),
('DATA-01','FR-RPT-02','Ngày total=0 và ngày chưa build','Đọc KPI kèm metadata','Rate NULL khi total=0; không khẳng định đã build nếu không ledger'),
('DATA-02','FR-RPT-02','Có snapshot MISSING','So sample với daily API','Sample reporting loại MISSING; API reporting gồm row; ghi rõ hai kỳ vọng'),
('DATA-03','FR-RPT-02','Có cha/con và chuyển nhánh','Đối chiếu tổng cây/ngày','Không cộng cha và con; total Fleet=telemetry đúng scope'),
('DATA-04','FR-VEH-02','ID 18 chữ số','Đọc JSON→client→export Excel text→import','ID giữ nguyên toàn bộ chữ số, join không sai'),
('DATA-05','FR-BAT-02','Nhiệt 55 và 55,1°C','Tính cảnh báo','55 không vượt, 55,1 vượt theo >55'),
('OPS-01','FR-OPS-02','Case mở và quyền ghi','PATCH cùng UUID 2 lần rồi đổi body cùng UUID','Retry kết quả cũ; không nhân audit/revision; body khác 409'),
('OPS-02','FR-OPS-02','Case đóng RESOLVED','PATCH sang IN_PROGRESS; rồi phát occurrence mới','PATCH bị 409; reopen chỉ theo consumer hợp lệ'),
('OPS-03','FR-OPS-02','VN calendar cấu hình, P1 lúc T6 16:00 không holiday','Tính hạn 4 giờ làm việc','Hạn T2 11:00 +07 nếu không ngày nghỉ; không tính T7/CN'),
('VER-01','FR-RPT-02','Có cursor cũ','Correction commit rồi lấy trang tiếp','422 yêu cầu bắt đầu lại; source version phản ánh commit'),
('VER-02','FR-TEL-02','Source job RUNNING','Gọi daily và vehicles','Daily rebuilding=true; list 503 theo contract'),
('VER-03','FR-TEL-02','MV đang khớp nguồn','Correction commit trước refresh MV','Đọc raw fallback, không dùng MV cũ; meta.projection đúng'),
('EXP-01','FR-OPS-03','CSV hơn 200 dòng có quote/newline/formula','Export và parse CSV','Số dòng/manifest đúng, escape và chống formula theo renderer'),
('EXP-02','FR-OPS-03','Dataset vượt row/byte cap','Export','422 JSON; không xuất CSV cắt cụt'),
('FAIL-01','FR-RPT-02','Redis test mất kết nối, DB khỏe','Đọc hai route đã cache','200 từ DB, dữ liệu theo revision mới; recovery không phục vụ key cũ'),
('FAIL-02','FR-RPT-02','DB test mất kết nối/query timeout','Đọc list/daily','503 sanitize, không giả data=[]'),
('TX-01','FR-OPS-02','Gây lỗi ghi audit/ledger trên DB test','PATCH hoặc rebuild','Rollback cả dữ liệu và ledger; không có trạng thái dở'),
('ASN-02','FR-ASN-02','Hai lệnh giao master cùng xe cùng thời gian','Gửi đồng thời','Chỉ một thành công; lệnh còn lại conflict; không hai active master'),
('CHG-02','FR-CHG-02','Webhook phiên sạc trùng external_id','Gửi lặp và gửi meter cuối nhỏ hơn đầu','Một phiên; dữ liệu meter sai bị quarantine/disputed; không ghi kWh âm'),
('CST-02','FR-CST-02','Cùng hóa đơn đã gắn WO và expense','Tính báo cáo theo currency','Không đếm đôi; khác currency không cộng khi thiếu tỷ giá'),
('REC-01','FR-INT-02','Backup DB/file trên môi trường riêng','Restore vào DB mới; đối soát row/hash/lineage','Dữ liệu sử dụng được; đo RPO/RTO, lưu biên bản trước go-live')]
for cid,refs,pre,steps,expected in extra:case('UAT-DETAIL-'+cid,refs,pre,steps,expected,'G1/G2' if cid.startswith(('ASN','CHG','CST')) else 'G0')
write('08_UAT_Va_Ma_Tran_Truy_Vet.md','Kịch bản UAT và ma trận truy vết','''## 1. Chiến lược nghiệm thu

Mọi case dưới đây là thiết kế kiểm thử, trạng thái Chưa thực thi. Không suy kết quả pass từ việc project đã có test tương ứng. G0 dùng DB PostgreSQL/Redis kiểm thử riêng, không reset/UAT thật; G1–G3 thực thi khi chức năng có triển khai. Chuẩn bị manifest dataset, timezone, cấu hình quyền, build commit, schema version, actor và ngày kiểm thử.

Mỗi ca lưu expected/actual, request đã bỏ token, response, truy vấn đối soát, audit/ledger/run ID và ảnh khi có UI; defect có severity, owner, bản sửa và retest. Test positive và negative; race/rollback chạy trên môi trường test có thể kiểm soát.

Điều kiện vào: baseline requirement đã duyệt cho giai đoạn, nguồn tham chiếu sẵn, môi trường tách biệt, tài khoản từng vai trò và fixture đã nạp. Điều kiện ra đề xuất: 100% Must trong giai đoạn được chạy và đạt; không còn lỗi gây rò quyền/mất dữ liệu/tính sai KPI trọng yếu; lỗi còn lại được PO ký chấp nhận; có diễn tập rollback/restore, hướng dẫn và bàn giao. Không yêu cầu G2/G3 đạt trước release G0.

## 2. Kịch bản chi tiết

'''+table(['Case','Yêu cầu','Giai đoạn','Ưu tiên','Tiền điều kiện','Bước thực hiện','Kết quả mong đợi','Trạng thái','Bằng chứng'],uat)+'''
## 3. Ma trận truy vết

'''+table(['Requirement','Phân hệ','Giai đoạn','UAT liên kết','Nguồn'],[[r[0],r[1],r[2],', '.join(u[0] for u in uat if r[0] in u[1]),r[-1]] for r in reqrows])+'''
## 4. Kiểm thử sẵn có trong repo cần tham chiếu

FleetTelemetryReconciliationTest, VehicleRecreateIntegrationTest, TelemetryReportHttpIntegrationTest, TelemetryRevisionCacheIntegrationTest, TelemetryProjectionExportIntegrationTest, ActionListWriteIntegrationTest, ActionListHttpIntegrationTest, ScopeAccessTest, ScopeGrantIntegrationTest và golden/replay tests là nguồn tham khảo kỹ thuật. Chạy lại bằng Gradle/Testcontainers trong đợt nghiệm thu; báo cáo BRD này không thực thi hoặc xác nhận kết quả runtime của chúng.
''')
openitems=[
('DEC-01','Định nghĩa reporting nghiệp vụ','PO + vận hành','Chọn OK/PARTIAL hay có snapshot; đổi tên/phiên bản field và dashboard','Trước chốt KPI G0'),
('DEC-02','Master dữ liệu và quyền sửa','Kiến trúc + chủ nguồn','Xác định dịch vụ chủ xe/driver/assignment/tenant; field readonly và sync conflict','Trước G1'),
('DEC-03','Lịch sử tổ chức và người giữ','BA + dữ liệu','Effective time cho ownership/holder/path; replay SCD1 và điều chuyển nội bộ','Trước G1'),
('DEC-04','Quy tắc chồng phân công','Điều phối','Một master/xe hay nhiều DRIVER theo ca; quy tắc khoảng thời gian và exception','Trước ASN'),
('DEC-05','Ngưỡng an toàn pin theo model','Kỹ thuật + nhà sản xuất','Ngưỡng SOC/SOH/nhiệt/cờ bảo vệ, hysteresis/cooldown; không dùng query threshold như chứng nhận an toàn','Trước alert khách hàng'),
('DEC-06','Nguồn lịch sử SOH','Dữ liệu + telemetry','Snapshot hàng ngày hoặc raw lịch sử đủ coverage; không backfill giả','Trước trend pin'),
('DEC-07','Giao thức/scale và mapping thiết bị','Nhà cung cấp + tích hợp','ICD/protobuf/version firmware; scale năng lượng/capacity, timestamp, hiệu lực IMEI','Trước ingest production'),
('DEC-08','SLA và quy mô tải','PO + hạ tầng','Xe/message/s/người đồng thời, retention, p95, availability, RPO/RTO','Trước ký NFR'),
('DEC-09','IAM và Grafana đa khách hàng','Bảo mật + hạ tầng','SSO, lifecycle, datasource isolation; API grant không bảo vệ SQL trực tiếp','Trước production'),
('DEC-10','Nguồn sạc và biểu giá','Kế toán + đối tác sạc','CPO/EVSE API, kWh, tariff, thuế, currency, qua đêm, hoàn tiền','Trước G2'),
('DEC-11','TCO và ghi nhận tài chính','Kế toán','CAPEX/OPEX/khấu hao, tỷ giá, kỳ khóa, tránh double-count','Trước CST'),
('DEC-12','Ngưỡng duyệt và phân tách nhiệm vụ','Khách hàng','Duyệt WO/PO/expense/stock; hạn mức và người thay thế','Trước nghiệp vụ liên quan'),
('DEC-13','Thu thập request log thật','Backend + vận hành','Writer/collector production; tenant attribution và bảo vệ PII','Trước report request thực'),
('DEC-14','Chính sách lưu giữ và file','Chủ dữ liệu + bảo mật','GPS/raw/audit/ảnh/chứng từ: mục đích, retention, masking, file cap','Trước production'),
('DEC-15','Múi giờ nhiều quốc gia','PO + khách hàng','Hiện tại +07; Indonesia và nước khác dùng timezone nào; phân bổ ngày/kỳ','Trước rollout đa quốc gia')]
write('09_Pham_Vi_Lo_Trinh_Rui_Ro_Va_Phe_Duyet.md','Lộ trình, rủi ro, quyết định mở và phê duyệt','''## 1. Lộ trình theo cổng nghiệm thu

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

'''+table(['Mã','Chủ đề','Người quyết định đề xuất','Thông tin cần chốt','Hạn theo cổng'],openitems)+'''
## 4. Kế hoạch chuyển đổi dữ liệu

Bước 1: chốt source of truth và mapping field; lấy extract có manifest/checksum, mask PII theo quyền. Bước 2: profiling duplicate/NULL/FK/timezone/enum; phân loại lỗi chặn và cảnh báo. Bước 3: import identity/tenant trước xe/driver và assignment; telemetry theo mapping hiệu lực; không nhập ground_truth làm dữ liệu sản xuất. Bước 4: build ngày theo pipeline, kiểm tra totals/rates/lineage. Bước 5: chạy song song báo cáo cũ–mới trên kỳ được chọn, giải trình chênh lệch định nghĩa. Bước 6: ký đối soát, khóa đợt dữ liệu, cutover với checkpoint/rollback. Bước 7: theo dõi freshness, lỗi ingest và truy cập trong hypercare theo thời hạn được ký.

## 5. Checklist bàn giao

Requirement và dictionary theo phiên bản; ma trận quyền và người cấp; script migration/rollback; bộ nguồn đã mask; API/schema contract; test/UAT evidence; hướng dẫn nghiệp vụ; runbook, SLA/calendar, owner trực; backup/restore report; secrets được bàn giao qua kênh quản trị; kế hoạch monitoring và support. Không ghi credential vào BRD.

## 6. Mẫu xác nhận

Phiên bản tài liệu: ____; hash gói: ____; phạm vi giai đoạn: ____; các DEC đã đóng: ____; ngoại lệ chấp nhận và ngày xử lý: ____; điều kiện release: ____.

Nhà tài trợ: ____ / ngày ____; Product Owner: ____ / ngày ____; quản lý vận hành: ____ / ngày ____; kỹ thuật/dữ liệu: ____ / ngày ____; QA/đại diện khách hàng: ____ / ngày ____; tài chính/bảo mật khi liên quan: ____ / ngày ____.

Mọi ô trên để trống có chủ ý. Tài liệu không tự gắn nhãn Approved hoặc UAT Passed.
''')
# Source index: list evidence paths and hashes of relevant project files without reading credentials.
source_rows=[]
for p in sorted(ROOT.rglob('*')):
 if not p.is_file():continue
 rel=p.relative_to(ROOT)
 if any(x in rel.parts for x in ['.git','.gradle','build','.idea','.aws','.agents','.codex','certs','brd-b2b-ev']):continue
 if p.suffix not in ['.md','.java','.sql','.yml','.yaml','.json','.py','.kts']:continue
 source_rows.append([str(rel),hashlib.sha256(p.read_bytes()).hexdigest()])
with (OUT/'project_evidence_index.csv').open('w',newline='') as f:
 w=csv.writer(f);w.writerow(['project_path','sha256']);w.writerows(source_rows)
write('10_Nguon_Tham_Chieu_Va_Glossary.md','Nguồn tham chiếu, giới hạn bằng chứng và thuật ngữ',r'''
## 1. Nguồn và cách sử dụng

SRC-01 /home/tts/Downloads/BRD_Tham_Khao_Fleetio_Tieng_Viet.pdf: đọc nội dung PDF 20 nhóm nghiệp vụ, stakeholders, luồng và field gợi ý. Tài liệu tự ghi đây là phân tích tham khảo, không phải BRD nội bộ Fleetio. Bộ BRD này dùng nó làm nguồn ý tưởng, không xác minh tình trạng tính năng Fleetio trên web hoặc sao chép giả định thành hiện trạng dự án.

SRC-02 /home/tts/Downloads/datauat/: ba JSON vehicle, driver và asset_assignment. Thống kê số lượng, field, kiểu JSON, tỷ lệ NULL và kiểm tra reference ở 05/Excel. Không chép giá trị PII/ciphertext.

SRC-03 /home/tts/Downloads/telemetry_sample (2)/: README, generate_telemetry.py, device map, latest battery, ODO, trip, raw, ground_truth. Quy tắc sample và case cài sẵn được giữ nguồn; ground truth không tự trở thành expected cho contract API khác định nghĩa.

SRC-04 README.md, build.gradle.kts, src/main/resources/application.yml, src/main/resources/db/migration/V1..V27: stack, cấu hình, schema nguồn/report/ops, ledger và MV. Sự tồn tại bảng không chứng minh luồng tác nghiệp đã hoạt động.

SRC-05 docs/decisions/004..010, docs/data-dictionary-j1.md, docs/data-dictionary-j2.md, docs/snapshot-vs-rollup-j1.md: metric, snapshot, rollup, event contract, tenant, replay. Phụ lục schema giữ nguyên version nguồn; có phần cũ hơn W5.

SRC-06 docs/w5-telemetry-query-contract.md, docs/w5-action-list-query-contract.md, docs/w5-request-report-query-contract.md, docs/w5-dataset-version-contract.md, docs/w5-j2-telemetry-projection-export.md: nguồn ưu tiên khi mô tả route mới, scope, cursor, ledger/cache/projection/export; đối chiếu controller và domain source. Nếu docs lịch sử khác route mới, ghi xung đột thay vì hợp nhất ngầm.

SRC-07 src/main/java/com/company/report/: adapter/in, usecase, domain, adapter/out của fleet/identityreport/telemetry/errorcase/requestreport/alerting/ingest/shared. Kiểm tra trạng thái error case, quyền, response/metadata và giới hạn thực thi theo mã hiện có.

SRC-08 src/test/, client-generator/, bench/, grafana/: fixtures, edge cases, golden/replay, dashboard và kết quả benchmark đã lưu. Sự tồn tại test/kết quả lịch sử không thay việc chạy nghiệm thu phiên bản hiện tại. Không thực thi ứng dụng, không can thiệp database/UAT trong đợt biên soạn này.

SRC-09 frontend.md: phần đầu đánh dấu kế hoạch frontend riêng đã dừng; chỉ dùng làm lịch sử/ý tưởng, không dùng làm cam kết đã có UI.

project_evidence_index.csv lưu đường dẫn/hash các file project thuộc nhóm tài liệu/mã/cấu hình liên quan; source_manifest.json lưu file dữ liệu và checksum. Index là kiểm kê bằng chứng, không phải tuyên bố review từng dòng source. Tài liệu Word/Excel được sinh từ nội dung chuẩn Markdown và dữ liệu aggregate bằng tools/build_documents.py, dùng thư viện chuẩn Python.

## 2. Mức độ tin cậy và giới hạn

Ưu tiên mã và contract route hiện tại cho hành vi API; migration cho DDL theo phiên bản; file dữ liệu cho điều quan sát được; PDF cho ý tưởng mở rộng. Quyết định business cuối cùng thuộc stakeholder. Phân loại HT không đồng nghĩa production-ready; DL không đồng nghĩa dữ liệu đầy đủ lịch sử; ĐX cần thiết kế triển khai. Những trường chưa suy được do toàn NULL được đánh dấu; không tự gán kiểu hoặc NOT NULL từ tỷ lệ sample.

## 3. Thuật ngữ

| Thuật ngữ | Định nghĩa |
| --- | --- |
| Organization | Tổ chức pháp nhân/chủ thể kinh doanh |
| Tenant node / scope | Node tổ chức dùng phân vùng dữ liệu/quyền, có cây path |
| Owner / holder / manager | Chủ sở hữu / người giữ / đơn vị quản lý; không đồng nhất |
| Driver / user_account | Người vận hành xe / tài khoản đăng nhập; liên kết tùy chọn |
| Snapshot | Ảnh dữ liệu tại grain và ngày xác định |
| Rollup | Số tổng hợp từ snapshot/sự kiện theo grain scope/ngày/giờ |
| Grain | Tập khóa xác định ý nghĩa đúng một dòng |
| SOC / SOH | Mức pin khả dụng / sức khỏe pin; phần trăm khác nhau |
| ODO | Số công-tơ-mét tích lũy; delta khác quãng đường chuyến nếu thiếu dữ liệu |
| IMEI / serial pin | Định danh thiết bị thông tin / định danh vật lý pin |
| Occurred / received | Thời điểm xảy ra nghiệp vụ / hệ thống nhận được |
| Revision xe | Phiên bản metric từng xe/ngày |
| Dataset revision | Counter ghi dữ liệu thành công trong ledger |
| Lifecycle token | Dấu phiên bản trạng thái các lần chạy job, gồm cả thất bại |
| MV projection | Materialized view tối ưu đọc khi vector nguồn khớp |
| data_as_of | Watermark dataset theo committed_at, khác giờ tạo response |
| Idempotency | Lặp cùng lệnh không tạo tác động nghiệp vụ thêm |
| Lineage | Liên hệ từ dòng báo cáo đến run/sự kiện/nguồn |
| Issue / error case | Sự cố xe / ca lỗi phần mềm hoặc vận hành hệ thống |
| WO / service entry | Phiếu sửa chữa / bản ghi dịch vụ đã hoàn tất |
| kW / kWh | Công suất / năng lượng; không thay thế nhau |
| TCO | Tổng chi phí sở hữu theo chính sách tài chính được duyệt |
| UAT / RTM | Nghiệm thu người dùng / ma trận truy vết yêu cầu–kiểm thử |
''')
# Portable XLSX, all identifiers and specifications are text cells to preserve exact values.
def excel_col(n):
 s=''
 while n:n,r=divmod(n-1,26);s=chr(65+r)+s
 return s
sheets=[('Huong_dan',[['Nội dung','Hướng dẫn'],['Trạng thái','Dự thảo 1.0 ngày 22/10/2026, chưa ký duyệt, UAT chưa chạy'],['Nguon_fields','Mọi field trong mảng JSON; kiểu/NULL là quan sát, không phải schema'],['Raw_fields','Field payload mẫu; scale theo generator, cần protocol production'],['De_xuat_fields','Thiết kế bổ sung; Y bắt buộc, N có điều kiện; common_record dùng chung'],['Requirements_UAT','Truy vết yêu cầu và kịch bản chưa thực thi'],['PII','Không chứa giá trị cá nhân/ciphertext/credential từ UAT']]),
('Nguon_fields',[['Thực thể','Field','Định nghĩa','Kiểu JSON','Bắt buộc schema','NULL','Enum quan sát','Kiểm tra','Phân loại','Nguồn']]+fieldrows),
('Raw_fields',[['Message','Field','Kiểu JSON','Scale sample','Đơn vị','Nguồn']]+rawrows),
('De_xuat_fields',[['Thực thể','Field','Kiểu logic','Bắt buộc Y/N','Định nghĩa/quy tắc','Trạng thái']]+newrows),
('Requirements',[['ID','Phân hệ','Giai đoạn','Ưu tiên','Bằng chứng','Actor','Yêu cầu','Tiêu chí chấp nhận','Nguồn']]+reqrows),
('UAT',[['Case','Requirements','Giai đoạn','Ưu tiên','Tiền điều kiện','Bước','Expected','Trạng thái','Bằng chứng']]+uat),
('Quyet_dinh',[['ID','Chủ đề','Owner đề xuất','Quyết định cần chốt','Cổng']]+openitems),
('Data_profile',[['Kiểm tra','Kết quả','Diễn giải']]+findings),
('Source_manifest',[['File','Rows','SHA256']]+profiles)]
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
(OUT/'BRD_B2B_Xe_Dien_Tong_Hop.html').write_text('''<!doctype html><html lang="vi"><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>BRD B2B quản lý xe điện</title><style>body{font:16px/1.6 system-ui,sans-serif;color:#173047;background:#f2f5f9;margin:0}main{max-width:1440px;margin:auto;background:white;padding:40px}h1,h2,h3{line-height:1.3;color:#123d60}h1{border-bottom:3px solid #16a085;padding-bottom:16px}article{margin-top:64px}.table{overflow:auto}table{border-collapse:collapse;width:100%;font-size:13px;margin:20px 0}td,th{border:1px solid #cad5df;padding:8px;text-align:left;vertical-align:top;min-width:110px;overflow-wrap:anywhere}th{background:#eaf2f8}pre{background:#edf2f7;overflow:auto;padding:16px;font-size:12px}a{color:#075f8c}@media print{body{background:white}main{padding:0}article{break-before:page}td,th{min-width:0;font-size:8px;padding:4px}h2,h3{break-after:avoid}tr{break-inside:avoid}}@page{size:A4 landscape;margin:15mm}</style><main><h1>Bộ BRD B2B quản lý xe điện</h1><p>Phiên bản 1.0 • 22/10/2026 • Dự thảo để thẩm định. Dùng Word để chỉnh sửa, Excel để rà soát trường và UAT.</p><ol>'''+nav+'</ol>'+''.join(htmlparts)+'</main></html>')
with zipfile.ZipFile(OUT/'BRD_B2B_Xe_Dien_Tong_Hop.docx','w',zipfile.ZIP_DEFLATED) as z:
 z.writestr('[Content_Types].xml',f'<Types xmlns="{CT}"><Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/><Default Extension="xml" ContentType="application/xml"/><Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/><Override PartName="/word/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.styles+xml"/></Types>')
 z.writestr('_rels/.rels',f'<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="{REL}/officeDocument" Target="word/document.xml"/></Relationships>')
 z.writestr('word/_rels/document.xml.rels',f'<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="{REL}/styles" Target="styles.xml"/></Relationships>')
 styles=f'<w:styles xmlns:w="{W}"><w:docDefaults><w:rPrDefault><w:rPr><w:rFonts w:ascii="Calibri" w:hAnsi="Calibri"/><w:sz w:val="22"/></w:rPr></w:rPrDefault></w:docDefaults><w:style w:type="paragraph" w:default="1" w:styleId="Normal"><w:name w:val="Normal"/></w:style>'
 for lv in range(1,7):styles+=f'<w:style w:type="paragraph" w:styleId="Heading{lv}"><w:name w:val="heading {lv}"/><w:basedOn w:val="Normal"/><w:pPr><w:keepNext/><w:spacing w:before="220" w:after="100"/><w:outlineLvl w:val="{lv-1}"/></w:pPr><w:rPr><w:b/><w:color w:val="123D60"/><w:sz w:val="{34-lv*2}"/></w:rPr></w:style>'
 z.writestr('word/styles.xml',styles+'<w:style w:type="paragraph" w:styleId="Code"><w:name w:val="Code"/><w:rPr><w:rFonts w:ascii="Consolas" w:hAnsi="Consolas"/></w:rPr></w:style></w:styles>')
 front=wp('BỘ TÀI LIỆU BRD','Heading1')+wp('Nền tảng B2B quản lý đội xe điện','Heading2')+wp('Phiên bản 1.0 | Ngày 22/10/2026 | Dự thảo đầy đủ để thẩm định')+wp('MỤC LỤC','Heading2')+''.join(wp(f'{i+1}. {title}') for i,(_,title,_) in enumerate(DOCS))+wp('Các heading có thể điều hướng trong Navigation Pane của Word. Sơ đồ Mermaid có mã nguồn để hiệu chỉnh; Excel đi kèm dùng rà soát các bảng nhiều cột.')+'<w:p><w:r><w:br w:type="page"/></w:r></w:p>'
 z.writestr('word/document.xml',f'<?xml version="1.0" encoding="UTF-8" standalone="yes"?><w:document xmlns:w="{W}"><w:body>'+front+''.join(wordparts)+'<w:sectPr><w:pgSz w:w="16838" w:h="11906" w:orient="landscape"/><w:pgMar w:top="700" w:right="700" w:bottom="700" w:left="700"/></w:sectPr></w:body></w:document>')
# Companion machine-readable tables.
for filename,headers,rows in [('data_dictionary_source.csv',sheets[1][1][0],fieldrows),('data_dictionary_proposed.csv',sheets[3][1][0],newrows),('requirements.csv',sheets[4][1][0],reqrows),('uat_cases.csv',sheets[5][1][0],uat)]:
 with (OUT/filename).open('w',encoding='utf-8-sig',newline='') as f:w=csv.writer(f);w.writerow(headers);w.writerows(rows)
readme=f'''# Bộ tài liệu BRD B2B quản lý đội xe điện

Phiên bản 1.0 — 22/10/2026. Dự thảo đầy đủ để review; chưa ký duyệt và chưa chạy UAT.

## Bắt đầu từ đâu

- [Word tổng hợp](BRD_B2B_Xe_Dien_Tong_Hop.docx): toàn bộ tài liệu để chỉnh sửa và thẩm định.
- [Excel trường dữ liệu, yêu cầu và UAT](BRD_B2B_Xe_Dien_Data_Dictionary_UAT.xlsx): 9 sheet, có lọc và cố định header, ID giữ text.
- [HTML tổng hợp](BRD_B2B_Xe_Dien_Tong_Hop.html): đọc trong trình duyệt, có mục lục; có thể in/lưu PDF bằng trình duyệt.

## Thành phần

'''+''.join(f'{i+1}. [{title}]({name})\n' for i,(name,title,_) in enumerate(DOCS))+f'''
## Quy mô bộ tài liệu

23 phân hệ; {len(reqrows)} yêu cầu; {len(fieldrows)} trường quan sát từ JSON; {len(rawrows)} trường payload raw theo loại bản tin; {len(newrows)} trường thiết kế bổ sung; {len(uat)} kịch bản UAT; {len(openitems)} quyết định cần chốt. Ngoài ra có phụ lục schema J1/J2 nguyên văn nguồn.

Phân biệt HT (có mã/contract), DL (có dữ liệu/schema), ĐX (đề xuất), CXN (cần xác nhận). Các tính năng sạc, bảo trì, kho và chi phí không được gán là đã có chỉ vì có trường/bảng tham chiếu.

## Nguồn và giới hạn

Dựa vào project hiện tại, PDF Fleetio được cung cấp, datauat và telemetry_sample (2) trong Downloads. Không đưa giá trị PII/ciphertext/token vào tài liệu. Không sửa code ứng dụng, không chạy job/DB UAT. Số liệu profiling được tính từ file; contract và UAT cần thẩm định theo giai đoạn. Bản Word giữ sơ đồ dạng mã Mermaid có thể chỉnh sửa; chưa render thành ảnh. HTML có bảng cuộn ngang; Excel phù hợp để review bảng nhiều cột. Không có PDF xuất sẵn vì môi trường chưa có công cụ render PDF/Word.

## Sinh lại tài liệu

Chạy từ project: `python3 docs/brd-b2b-ev/tools/build_documents.py`. Script dùng thư viện chuẩn, đọc đúng các thư mục Downloads đã nêu. Nội dung gốc được quản lý trong script và các phụ lục nguồn; sửa Markdown trực tiếp rồi chạy lại script sẽ bị ghi đè, vì vậy phải cập nhật nội dung trong script khi muốn tái sinh đồng bộ Word/HTML/Excel. source_manifest.json và project_evidence_index.csv hỗ trợ đối chiếu nguồn.
'''
(OUT/'README.md').write_text(readme)
# Deliver one portable archive, excluding the archive itself.
with zipfile.ZipFile(OUT/'Bo_Tai_Lieu_BRD_B2B_Xe_Dien_v1.0.zip','w',zipfile.ZIP_DEFLATED) as z:
 for p in sorted(OUT.rglob('*')):
  if p.is_file() and p.suffix!='.zip':z.write(p,p.relative_to(OUT))
print(json.dumps({'documents':len(DOCS),'source_fields':len(fieldrows),'raw_fields':len(rawrows),'proposed_fields':len(newrows),'requirements':len(reqrows),'uat_cases':len(uat),'output':str(OUT)},ensure_ascii=False))

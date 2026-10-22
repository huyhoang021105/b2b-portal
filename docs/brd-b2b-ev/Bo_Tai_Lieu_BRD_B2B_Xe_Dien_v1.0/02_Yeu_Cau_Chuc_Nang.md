# Danh mục yêu cầu chức năng chi tiết

Phiên bản: 1.0 · Ngày: 22/10/2026 · Trạng thái: Dự thảo đầy đủ để thẩm định nghiệp vụ

## 1. Quy ước yêu cầu

Mỗi phân hệ có ba yêu cầu: FR-<mã>-01 thực hiện luồng chính; -02 kiểm soát quy tắc/ngoại lệ; -03 tra cứu, bằng chứng và đầu ra. G0 là phạm vi củng cố hiện có; các phần tác nghiệp G1–G3 là thiết kế đề xuất. Must trong giai đoạn không đồng nghĩa có sẵn. Các bản ghi nghiệp vụ bổ sung phải có scope, audit và version như từ điển dữ liệu.

## ORG. Tổ chức và cây tenant

| Thuộc tính | Đặc tả |
| --- | --- |
| Giai đoạn / bằng chứng | G0/G1; HT: dim/report; ĐX: quản trị tác nghiệp |
| Tác nhân | Quản trị tổ chức |
| Tiền điều kiện | Có organization và country hợp lệ |
| FR-ORG-01 — Luồng chính | Tạo node → chọn cha → cấp mã/path → gán tổ chức → kích hoạt |
| FR-ORG-02 — Quy tắc / ngoại lệ | Không tạo vòng cây; sửa cha/path không được làm sai quyền và lịch sử; node gốc theo country; Node đang có xe/quyền không xóa cứng; điều chuyển cây phải đánh giá replay lịch sử |
| FR-ORG-03 — Dữ liệu / đầu ra | organization_id,tenant_id,parent_tenant_id,tenant_path,country_code,org_unit_type; cung cấp danh sách/chi tiết/lịch sử theo quyền |
| Điều kiện sau | Giao dịch thành công lưu đầy đủ dữ liệu và audit; thất bại không để trạng thái ghi dở. Với đọc báo cáo: trả dữ liệu cùng metadata nhất quán. |
| Tiêu chí chấp nhận | Node con chỉ xuất hiện đúng scope; sửa path có kế hoạch chuyển đổi và đối soát lịch sử |
| Nguồn | identity.tenant; rpt.dim_tenant; decision 006 |


## IAM. Tài khoản, vai trò và phân quyền

| Thuộc tính | Đặc tả |
| --- | --- |
| Giai đoạn / bằng chứng | G0/G1; HT: đọc grant và permission; ĐX: SSO/quản trị UI |
| Tác nhân | Quản trị bảo mật |
| Tiền điều kiện | Danh tính được xác thực; người cấp có quyền quản trị |
| FR-IAM-01 — Luồng chính | Tạo tài khoản → membership → gán role/scope/thời hạn → kiểm tra quyền → thu hồi |
| FR-IAM-02 — Quy tắc / ngoại lệ | DENY thắng ALLOW; scope client chỉ thu hẹp; không lộ credential vận hành; Thu hồi giữa hai lần đọc phải có hiệu lực ở request tiếp theo; không cho tự nâng quyền |
| FR-IAM-03 — Dữ liệu / đầu ra | user_account_id,role_id,permission_code,scope_mode,scope_path,effective_from,effective_until; cung cấp danh sách/chi tiết/lịch sử theo quyền |
| Điều kiện sau | Giao dịch thành công lưu đầy đủ dữ liệu và audit; thất bại không để trạng thái ghi dở. Với đọc báo cáo: trả dữ liệu cùng metadata nhất quán. |
| Tiêu chí chấp nhận | 401 thiếu token; 403 vượt scope; SELF_ONLY không thấy con; xuất CSV cùng quyền |
| Nguồn | shared ReportAccessService, PermissionChecker; authz.* |


## VEH. Hồ sơ xe và vòng đời

| Thuộc tính | Đặc tả |
| --- | --- |
| Giai đoạn / bằng chứng | G1; DL/HT: schema và report; ĐX: CRUD nghiệp vụ |
| Tác nhân | Quản lý đội xe |
| Tiền điều kiện | Tổ chức tồn tại; nguồn master được xác định |
| FR-VEH-01 — Luồng chính | Tiếp nhận xe → kiểm tra ID/VIN → ghi model/biển số/chủ sở hữu → kích hoạt → điều chuyển/bảo dưỡng/ngừng |
| FR-VEH-02 — Quy tắc / ngoại lệ | ID ổn định; giữ riêng owner/holder/manager; trạng thái OPERATIONAL/MAINTENANCE/RETIRED; VIN ngắn legacy đưa hàng đợi kiểm tra; không xóa lịch sử khi nguồn xóa/tạo lại |
| FR-VEH-03 — Dữ liệu / đầu ra | vehicle.id,vin,license_plate,model_code,product_type,status,lock_state,battery_serials; cung cấp danh sách/chi tiết/lịch sử theo quyền |
| Điều kiện sau | Giao dịch thành công lưu đầy đủ dữ liệu và audit; thất bại không để trạng thái ghi dở. Với đọc báo cáo: trả dữ liệu cùng metadata nhất quán. |
| Tiêu chí chấp nhận | Bộ lọc trả đúng xe; thay đổi trạng thái có actor/lý do; replay không nhân bản xe |
| Nguồn | biz.vehicle; vehicle.state.changed; VehicleRecreateIntegrationTest |


## DRV. Tài xế và hồ sơ hiệu lực

| Thuộc tính | Đặc tả |
| --- | --- |
| Giai đoạn / bằng chứng | G1; DL: driver; HT: report driver; ĐX: CRUD |
| Tác nhân | Điều phối |
| Tiền điều kiện | Tổ chức hợp lệ; kiểm tra trùng theo khóa cho phép |
| FR-DRV-01 — Luồng chính | Tạo hồ sơ → xác minh liên hệ → cập nhật hiệu lực/status → liên kết tài khoản nếu có |
| FR-DRV-02 — Quy tắc / ngoại lệ | Driver không đồng nghĩa user_account; phone_encrypted và phone_hash không hiển thị trực tiếp; Không có user_account_id vẫn cho phân công theo driver_id; giấy phép lái xe là trường bổ sung |
| FR-DRV-03 — Dữ liệu / đầu ra | driver.id,full_name,status,active,effective_from,effective_until,branch_path,user_account_id; cung cấp danh sách/chi tiết/lịch sử theo quyền |
| Điều kiện sau | Giao dịch thành công lưu đầy đủ dữ liệu và audit; thất bại không để trạng thái ghi dở. Với đọc báo cáo: trả dữ liệu cùng metadata nhất quán. |
| Tiêu chí chấp nhận | Tài xế không tài khoản vẫn tra được phân công; người không có quyền không thấy PII |
| Nguồn | biz.driver; datauat driver |


## ASN. Phân công và bàn giao xe

| Thuộc tính | Đặc tả |
| --- | --- |
| Giai đoạn / bằng chứng | G1; DL: asset_assignment; ĐX: lệnh nghiệp vụ |
| Tác nhân | Điều phối và tài xế |
| Tiền điều kiện | Xe và tài xế trong phạm vi; đủ điều kiện khai thác |
| FR-ASN-01 — Luồng chính | Chọn xe/tài xế → kiểm tra thời gian → tạo giao xe → nhận xe → trả/thu hồi → chốt km/SOC/tình trạng |
| FR-ASN-02 — Quy tắc / ngoại lệ | ĐX: tối đa một master DRIVER trong khoảng [from,to); kiểm tra xung đột atomic; giao xe MAINTENANCE/RETIRED bị chặn; Hai người giao đồng thời chỉ một lệnh thành công; trả xe thiếu ODO chuyển chờ bổ sung, không điền 0 |
| FR-ASN-03 — Dữ liệu / đầu ra | vehicle_id,driver_id,role,master,effective_from,effective_until,handover_id; cung cấp danh sách/chi tiết/lịch sử theo quyền |
| Điều kiện sau | Giao dịch thành công lưu đầy đủ dữ liệu và audit; thất bại không để trạng thái ghi dở. Với đọc báo cáo: trả dữ liệu cùng metadata nhất quán. |
| Tiêu chí chấp nhận | Không có hai master DRIVER chồng thời gian; lưu đủ người giao/nhận và chứng cứ |
| Nguồn | biz.asset_assignment; biz.assignment_batch/line |


## TEL. Tiếp nhận telemetry và quản lý thiết bị

| Thuộc tính | Đặc tả |
| --- | --- |
| Giai đoạn / bằng chứng | G0/G1; HT: pipeline; DL: raw/device map; ĐX: adapter nguồn thực |
| Tác nhân | Vận hành dữ liệu |
| Tiền điều kiện | Có mapping thiết bị–xe theo thời gian và hợp đồng bản tin |
| FR-TEL-01 — Luồng chính | Nhận bản tin → kiểm tra schema/thời gian → map thiết bị → chuẩn hóa đơn vị → lưu → build ngày |
| FR-TEL-02 — Quy tắc / ngoại lệ | Giữ occurred/received riêng; không map IMEI bằng biển số; duplicate không nhân bản metric; Thiết bị chưa map đưa quarantine; map ngoài hiệu lực không gán xe hiện tại cho bản tin cũ |
| FR-TEL-03 — Dữ liệu / đầu ra | message_type,received_at,payload.timestamp,imei,vehicle_id,mapping_effective_from; cung cấp danh sách/chi tiết/lịch sử theo quyền |
| Điều kiện sau | Giao dịch thành công lưu đầy đủ dữ liệu và audit; thất bại không để trạng thái ghi dở. Với đọc báo cáo: trả dữ liệu cùng metadata nhất quán. |
| Tiêu chí chấp nhận | 18.720 bản tin mẫu phân loại đúng; không lẫn dữ liệu xe khi đổi thiết bị |
| Nguồn | telemetry_sample raw; ops.ingest_event; telemetry.* |


## BAT. Pin, sức khỏe và cảnh báo

| Thuộc tính | Đặc tả |
| --- | --- |
| Giai đoạn / bằng chứng | G0/G1; HT: telemetry report; DL: latest battery; ĐX: vòng đời pin |
| Tác nhân | Quản lý đội xe / kỹ thuật viên |
| Tiền điều kiện | Có dữ liệu hợp lệ, thiết bị và đơn vị đo |
| FR-BAT-01 — Luồng chính | Xem SOC/SOH/nhiệt/chu kỳ → kiểm tra độ mới → xem cảnh báo → tạo issue khi cần |
| FR-BAT-02 — Quy tắc / ngoại lệ | SOH <80%; nhiệt >55°C theo query hiện có; ngưỡng kinh doanh cần duyệt theo loại pin; không coi null là bình thường; Bảng latest không cung cấp lịch sử SOH trước 02/10; stale phải hiện recorded_at |
| FR-BAT-03 — Dữ liệu / đầu ra | soc_pct,soh_pct,charge_cycles,cell_temp_max_c,recorded_at,battery_serials; cung cấp danh sách/chi tiết/lịch sử theo quyền |
| Điều kiện sau | Giao dịch thành công lưu đầy đủ dữ liệu và audit; thất bại không để trạng thái ghi dở. Với đọc báo cáo: trả dữ liệu cùng metadata nhất quán. |
| Tiêu chí chấp nhận | 80,0 không cảnh báo SOH; 79,9 có; 55,0 không vượt nhiệt, 55,1 có |
| Nguồn | TelemetryDay contract; biz.vehicle_battery_telemetry |


## TRP. Chuyến đi, vị trí và quãng đường

| Thuộc tính | Đặc tả |
| --- | --- |
| Giai đoạn / bằng chứng | G1; DL: trip/odometer; HT: daily metrics; ĐX: bản đồ tác nghiệp |
| Tác nhân | Điều phối / phân tích |
| Tiền điều kiện | Xe trong scope; thời gian và ODO đã chuẩn hóa |
| FR-TRP-01 — Luồng chính | Xem xe/ngày → xem chuyến → tra bản đồ → xem ODO → xử lý thiếu/không hợp lệ |
| FR-TRP-02 — Quy tắc / ngoại lệ | Chuyến qua đêm tính trip_count theo ngày bắt đầu; km theo ODO ngày; giữ nguồn đo riêng; ODO cuối nhỏ hơn đầu: delta null và INVALID_READING; không cộng quãng đường âm |
| FR-TRP-03 — Dữ liệu / đầu ra | trip.id,started_at,ended_at,distance_km,duration_seconds,data_quality,delta_km; cung cấp danh sách/chi tiết/lịch sử theo quyền |
| Điều kiện sau | Giao dịch thành công lưu đầy đủ dữ liệu và audit; thất bại không để trạng thái ghi dở. Với đọc báo cáo: trả dữ liệu cùng metadata nhất quán. |
| Tiêu chí chấp nhận | Chuyến 26→27/09 đếm một lần vào 26; km hai ngày không cộng trùng |
| Nguồn | biz.trip; biz.odometer_daily; sample README |


## RPT. Báo cáo đội xe, tổ chức và telemetry

| Thuộc tính | Đặc tả |
| --- | --- |
| Giai đoạn / bằng chứng | G0; HT |
| Tác nhân | Quản lý / phân tích |
| Tiền điều kiện | Được cấp quyền đọc; chọn ngày và scope |
| FR-RPT-01 — Luồng chính | Chọn ngày/scope → xem KPI → drill-down → kiểm tra watermark → xuất theo quyền |
| FR-RPT-02 — Quy tắc / ngoại lệ | Không cộng ancestor với descendant; active_rate 0–1; tỷ lệ phần trăm phải theo từng endpoint; Không có dữ liệu khác tổng bằng 0; source RUNNING có rebuilding hoặc 503 theo contract |
| FR-RPT-03 — Dữ liệu / đầu ra | snapshot_date,scope_path,total_vehicles,active_rate,revision,data_as_of; cung cấp danh sách/chi tiết/lịch sử theo quyền |
| Điều kiện sau | Giao dịch thành công lưu đầy đủ dữ liệu và audit; thất bại không để trạng thái ghi dở. Với đọc báo cáo: trả dữ liệu cùng metadata nhất quán. |
| Tiêu chí chấp nhận | Tổng xe bằng tổng 3 trạng thái và assigned+unassigned; Fleet=Telemetry denominator |
| Nguồn | rpt.*; /reports/*; /telemetry/* |


## OPS. Ca lỗi vận hành và Action List

| Thuộc tính | Đặc tả |
| --- | --- |
| Giai đoạn / bằng chứng | G0; HT |
| Tác nhân | On-call / vận hành CNTT |
| Tiền điều kiện | Có scope đọc và report:error-case:write cho lệnh ghi |
| FR-OPS-01 — Luồng chính | Lọc ca → nhận xử lý → IN_PROGRESS → ghi kết quả → RESOLVED/WONT_FIX; occurrence mới có thể reopen |
| FR-OPS-02 — Quy tắc / ngoại lệ | Idempotency-Key UUID; actor từ server; audit/command/ledger commit atomic; case NULL tenant không cho ghi; Sai chuyển trạng thái/key reuse khác body trả 409; retry cùng lệnh không thêm audit |
| FR-OPS-03 — Dữ liệu / đầu ra | case_id,fingerprint,severity,status,assignee_user_id,due_at,resolution_note; cung cấp danh sách/chi tiết/lịch sử theo quyền |
| Điều kiện sau | Giao dịch thành công lưu đầy đủ dữ liệu và audit; thất bại không để trạng thái ghi dở. Với đọc báo cáo: trả dữ liệu cùng metadata nhất quán. |
| Tiêu chí chấp nhận | Retry giữ kết quả; thu hồi quyền chặn request mới; rollback không tăng revision |
| Nguồn | ErrorCaseStatus; /action-list; V20–V26 |


## MON. Giám sát chất lượng dữ liệu và request

| Thuộc tính | Đặc tả |
| --- | --- |
| Giai đoạn / bằng chứng | G0; HT: query/alerts; thiếu collector request production |
| Tác nhân | Vận hành CNTT |
| Tiền điều kiện | Nguồn request log và job log đáng tin cậy |
| FR-MON-01 — Luồng chính | Theo dõi freshness/error rate/p95 → mở runbook → xử lý → kiểm tra phục hồi |
| FR-MON-02 — Quy tắc / ngoại lệ | Percentile tính từ raw duration đúng nhóm; TIMEOUT status 0 vẫn là lỗi; lịch SLA theo business calendar; Chưa có writer production request_log: không xem fixture là log thực |
| FR-MON-03 — Dữ liệu / đầu ra | bucket_hour,component,route_template,total_requests,error_count,p95_duration_ms; cung cấp danh sách/chi tiết/lịch sử theo quyền |
| Điều kiện sau | Giao dịch thành công lưu đầy đủ dữ liệu và audit; thất bại không để trạng thái ghi dở. Với đọc báo cáo: trả dữ liệu cùng metadata nhất quán. |
| Tiêu chí chấp nhận | Cửa sổ [from,to) tối đa 31 ngày; percentile không được lấy trung bình các nhóm |
| Nguồn | /requests/top-errors; /reports/requests/hourly; docs/runbooks |


## INS. Kiểm tra đầu ca/cuối ca

| Thuộc tính | Đặc tả |
| --- | --- |
| Giai đoạn / bằng chứng | G1; ĐX, tham khảo PDF BRD-07 |
| Tác nhân | Tài xế / quản lý vận hành |
| Tiền điều kiện | Xe được giao; form phiên bản đang hiệu lực |
| FR-INS-01 — Luồng chính | Chọn xe → ghi km/SOC → trả lời từng mục → đính ảnh → ký xác nhận → nộp → tạo issue nếu fail |
| FR-INS-02 — Quy tắc / ngoại lệ | Mục bắt buộc đủ mới nộp; lưu phiên bản form; fail an toàn chặn xuất xe theo chính sách được duyệt; Mất mạng giữ bản nháp; submit lặp không tạo hai issue; offline đầy đủ thuộc G3 |
| FR-INS-03 — Dữ liệu / đầu ra | inspection_id,template_version,vehicle_id,answers,submitted_at,signature_ref; cung cấp danh sách/chi tiết/lịch sử theo quyền |
| Điều kiện sau | Giao dịch thành công lưu đầy đủ dữ liệu và audit; thất bại không để trạng thái ghi dở. Với đọc báo cáo: trả dữ liệu cùng metadata nhất quán. |
| Tiêu chí chấp nhận | Fail mục phanh tạo một issue và trạng thái hạn chế khai thác đã cấu hình |
| Nguồn | PDF BRD-07; thiết kế mới |


## ISS. Sự cố kỹ thuật của xe

| Thuộc tính | Đặc tả |
| --- | --- |
| Giai đoạn / bằng chứng | G1; ĐX; khác error case hệ thống hiện có |
| Tác nhân | Tài xế / quản lý bảo trì |
| Tiền điều kiện | Xe xác định; scope đúng |
| FR-ISS-01 — Luồng chính | Báo sự cố → phân loại ảnh hưởng → xác nhận → chỉ định xử lý → liên kết WO → kiểm tra → đóng |
| FR-ISS-02 — Quy tắc / ngoại lệ | Issue gắn vehicle/pin; ghi mức ảnh hưởng khai thác; liên kết alert không tạo trùng theo source key; Issue nghiêm trọng chưa khắc phục không tự đưa xe về OPERATIONAL; đóng cần kết quả |
| FR-ISS-03 — Dữ liệu / đầu ra | issue_id,vehicle_id,battery_id,priority,safety_impact,source_ref,status; cung cấp danh sách/chi tiết/lịch sử theo quyền |
| Điều kiện sau | Giao dịch thành công lưu đầy đủ dữ liệu và audit; thất bại không để trạng thái ghi dở. Với đọc báo cáo: trả dữ liệu cùng metadata nhất quán. |
| Tiêu chí chấp nhận | Issue từ inspection/alert có nguồn; đóng WO không tự đóng mọi issue khi chưa xác nhận |
| Nguồn | PDF BRD-08; thiết kế mới |


## MNT. Bảo trì định kỳ và nhắc hạn

| Thuộc tính | Đặc tả |
| --- | --- |
| Giai đoạn / bằng chứng | G1; ĐX |
| Tác nhân | Quản lý bảo trì |
| Tiền điều kiện | Có lịch bảo trì theo model, nguồn ODO đủ tin cậy |
| FR-MNT-01 — Luồng chính | Cấu hình hạng mục → gán model/xe → tính đến hạn theo ngày/km → nhắc → lập WO → cập nhật mốc sau hoàn tất |
| FR-MNT-02 — Quy tắc / ngoại lệ | Đến hạn khi đạt một trong các ngưỡng đã bật; không reset mốc bằng lần tạo WO; ODO thiếu phải báo không xác định nhánh km; nhánh ngày vẫn tính; không tự coi chưa đến hạn |
| FR-MNT-03 — Dữ liệu / đầu ra | plan_id,task_code,interval_days,interval_km,last_completed_at,last_odo_km; cung cấp danh sách/chi tiết/lịch sử theo quyền |
| Điều kiện sau | Giao dịch thành công lưu đầy đủ dữ liệu và audit; thất bại không để trạng thái ghi dở. Với đọc báo cáo: trả dữ liệu cùng metadata nhất quán. |
| Tiêu chí chấp nhận | Hạn ngày hoặc km đều sinh nhắc; hoàn tất WO mới cập nhật mốc |
| Nguồn | PDF BRD-09/11; thiết kế mới |


## WO. Phiếu sửa chữa và lịch sử dịch vụ

| Thuộc tính | Đặc tả |
| --- | --- |
| Giai đoạn / bằng chứng | G1; ĐX |
| Tác nhân | Quản lý bảo trì / kỹ thuật viên |
| Tiền điều kiện | Issue/nhắc hạn/xe tồn tại; nhà cung cấp được duyệt |
| FR-WO-01 — Luồng chính | Tạo DRAFT → duyệt APPROVED → IN_PROGRESS → ghi công/phụ tùng → hoàn tất COMPLETED → đối soát CLOSED |
| FR-WO-02 — Quy tắc / ngoại lệ | Chi phí = công + phụ tùng + dịch vụ theo tiền tệ; người duyệt theo hạn mức; một service entry cho một lần hoàn tất; Thiếu công việc/kết quả bắt buộc không hoàn tất; hủy sau xuất kho cần hoàn trả/chứng từ |
| FR-WO-03 — Dữ liệu / đầu ra | work_order_id,vehicle_id,issue_id,status,labor_cost,parts_cost,completed_at; cung cấp danh sách/chi tiết/lịch sử theo quyền |
| Điều kiện sau | Giao dịch thành công lưu đầy đủ dữ liệu và audit; thất bại không để trạng thái ghi dở. Với đọc báo cáo: trả dữ liệu cùng metadata nhất quán. |
| Tiêu chí chấp nhận | Hoàn tất tạo đúng một lịch sử dịch vụ; chi phí không bị cộng lại từ cả WO và service entry |
| Nguồn | PDF BRD-10/11; thiết kế mới |


## CHG. Sạc điện và đối soát năng lượng

| Thuộc tính | Đặc tả |
| --- | --- |
| Giai đoạn / bằng chứng | G2; ĐX; cờ charging hiện có không phải giao dịch sạc |
| Tác nhân | Quản lý năng lượng / kế toán |
| Tiền điều kiện | Nguồn EVSE/CPO hoặc nhập tay được chỉ định; xe/trạm/biểu giá rõ |
| FR-CHG-01 — Luồng chính | Mở phiên → ghi start meter/SOC → nhận kết thúc → tính kWh/chi phí → đối soát hóa đơn |
| FR-CHG-02 — Quy tắc / ngoại lệ | Meter kWh cuối >= đầu; chi phí theo biểu giá version và currency; giữ energy from meter khác SOC estimate; Mất bản tin kết thúc để INCOMPLETE; hoàn tiền/điều chỉnh là giao dịch liên kết; không sửa âm thầm phiên settled |
| FR-CHG-03 — Dữ liệu / đầu ra | session_id,external_session_id,meter_start_kwh,meter_end_kwh,energy_kwh,tariff_version,total_amount; cung cấp danh sách/chi tiết/lịch sử theo quyền |
| Điều kiện sau | Giao dịch thành công lưu đầy đủ dữ liệu và audit; thất bại không để trạng thái ghi dở. Với đọc báo cáo: trả dữ liệu cùng metadata nhất quán. |
| Tiêu chí chấp nhận | Retry webhook không trùng phiên; sạc qua đêm phân bổ kỳ theo policy; chưa đối soát không ghi là settled |
| Nguồn | PDF BRD-06; thiết kế EV mới |


## CST. Chi phí, TCO và phân bổ

| Thuộc tính | Đặc tả |
| --- | --- |
| Giai đoạn / bằng chứng | G2; ĐX |
| Tác nhân | Kế toán / nhà quản lý |
| Tiền điều kiện | Nguồn chứng từ, tiền tệ và kỳ rõ |
| FR-CST-01 — Luồng chính | Nhận chi phí → phân loại → kiểm trùng → duyệt → phân bổ xe/đơn vị → báo cáo |
| FR-CST-02 — Quy tắc / ngoại lệ | Không trộn VND/IDR khi chưa quy đổi; tách CAPEX/OPEX; TCO không cộng hai lần WO/expense/invoice; Thiếu km thì cost/km null; missing hóa đơn gắn cờ; bút toán khóa kỳ chỉ điều chỉnh có liên kết |
| FR-CST-03 — Dữ liệu / đầu ra | expense_id,cost_type,amount,currency,vehicle_id,posting_date,source_ref; cung cấp danh sách/chi tiết/lịch sử theo quyền |
| Điều kiện sau | Giao dịch thành công lưu đầy đủ dữ liệu và audit; thất bại không để trạng thái ghi dở. Với đọc báo cáo: trả dữ liệu cùng metadata nhất quán. |
| Tiêu chí chấp nhận | Tổng đối soát theo nguồn; một chứng từ một bút toán hiệu lực; cost/km đúng mẫu số |
| Nguồn | PDF BRD-15; thiết kế mới |


## WAR. Bảo hành và sửa chữa nhà cung cấp

| Thuộc tính | Đặc tả |
| --- | --- |
| Giai đoạn / bằng chứng | G2; DL: warranty fields; ĐX: claim workflow |
| Tác nhân | Quản lý bảo trì |
| Tiền điều kiện | Có điều khoản thời gian/km theo xe hoặc pin |
| FR-WAR-01 — Luồng chính | Nạp hợp đồng → kiểm tra hạn → tạo claim → gửi → ghi quyết định → phân bổ chi phí được bồi hoàn |
| FR-WAR-02 — Quy tắc / ngoại lệ | Hết hạn khi vượt điều kiện đã ký; lưu policy_version và exclusion; serial pin đúng hiệu lực; Thiếu ngày/km không khẳng định còn bảo hành; chuyển pin phải giữ lịch sử |
| FR-WAR-03 — Dữ liệu / đầu ra | warranty_id,asset_id,start_date,end_date,mileage_limit,claim_status; cung cấp danh sách/chi tiết/lịch sử theo quyền |
| Điều kiện sau | Giao dịch thành công lưu đầy đủ dữ liệu và audit; thất bại không để trạng thái ghi dở. Với đọc báo cáo: trả dữ liệu cùng metadata nhất quán. |
| Tiêu chí chấp nhận | Kiểm biên đúng ngày/km; chi phí được bảo hành không cộng hai lần vào chi phí doanh nghiệp |
| Nguồn | biz.vehicle warranty_*; PDF BRD-14 |


## INV. Kho phụ tùng và mua hàng

| Thuộc tính | Đặc tả |
| --- | --- |
| Giai đoạn / bằng chứng | G2; ĐX, triển khai theo nhu cầu |
| Tác nhân | Thủ kho / mua hàng / người duyệt |
| Tiền điều kiện | Kho/part/vendor hợp lệ; phân quyền theo kho và tổ chức |
| FR-INV-01 — Luồng chính | Yêu cầu mua → PO → duyệt → nhận hàng → nhập → xuất WO → hoàn trả/kiểm kê |
| FR-INV-02 — Quy tắc / ngoại lệ | Không xuất vượt available trừ policy; mọi biến động có journal; PO nhận vượt chỉ khi trong dung sai đã duyệt; Nhận một phần giữ PO mở; hủy WO không xóa journal đã ghi |
| FR-INV-03 — Dữ liệu / đầu ra | part_id,warehouse_id,quantity,unit_cost,purchase_order_id,journal_type; cung cấp danh sách/chi tiết/lịch sử theo quyền |
| Điều kiện sau | Giao dịch thành công lưu đầy đủ dữ liệu và audit; thất bại không để trạng thái ghi dở. Với đọc báo cáo: trả dữ liệu cùng metadata nhất quán. |
| Tiêu chí chấp nhận | Nhập/xuất đồng thời không âm tồn ngoài policy; trace được PO→kho→WO |
| Nguồn | PDF BRD-12/13; thiết kế mới |


## INT. Tích hợp, nhập/xuất và đồng bộ

| Thuộc tính | Đặc tả |
| --- | --- |
| Giai đoạn / bằng chứng | G0/G1/G2; HT: ingest/backfill/export; ĐX: connector nghiệp vụ |
| Tác nhân | Vận hành tích hợp |
| Tiền điều kiện | Có schema/version, khóa định danh, quyền nguồn và sandbox |
| FR-INT-01 — Luồng chính | Nạp file/webhook → validate → preview lỗi → commit theo batch → theo dõi retry/DLQ → đối soát |
| FR-INT-02 — Quy tắc / ngoại lệ | Idempotent theo nguồn+external_id/version; không đưa token nội bộ vào browser; export theo scope; Unknown field/schema đưa lỗi rõ; poison message cách ly; correction không xóa lịch sử gốc |
| FR-INT-03 — Dữ liệu / đầu ra | integration_id,external_id,event_id,schema_version,received_at,job_run_id; cung cấp danh sách/chi tiết/lịch sử theo quyền |
| Điều kiện sau | Giao dịch thành công lưu đầy đủ dữ liệu và audit; thất bại không để trạng thái ghi dở. Với đọc báo cáo: trả dữ liệu cùng metadata nhất quán. |
| Tiêu chí chấp nhận | File lỗi ghi số dòng/trường; không commit nửa batch nếu chọn atomic; checksum export khớp |
| Nguồn | /api/v1/events; client-generator; Parquet runners |


## NTF. Thông báo và tự động hóa

| Thuộc tính | Đặc tả |
| --- | --- |
| Giai đoạn / bằng chứng | G1/G2; HT: alert nội bộ; ĐX: inbox/kênh ngoài |
| Tác nhân | Quản lý vận hành / quản trị |
| Tiền điều kiện | Có rule active và người nhận được phép xem đối tượng |
| FR-NTF-01 — Luồng chính | Trigger → đánh giá scope → gom/dedupe → gửi → retry → xác nhận/đóng |
| FR-NTF-02 — Quy tắc / ngoại lệ | Không gửi token/PII thừa; dedupe theo rule/entity/window; cooldown cấu hình; gửi ngoài cần cấu hình quản trị; Lỗi gửi không rollback giao dịch nghiệp vụ; quá retry vào hàng đợi xử lý |
| FR-NTF-03 — Dữ liệu / đầu ra | notification_id,rule_id,entity_id,channel,status,attempt_count; cung cấp danh sách/chi tiết/lịch sử theo quyền |
| Điều kiện sau | Giao dịch thành công lưu đầy đủ dữ liệu và audit; thất bại không để trạng thái ghi dở. Với đọc báo cáo: trả dữ liệu cùng metadata nhất quán. |
| Tiêu chí chấp nhận | Một trigger lặp không spam; người bị thu hồi quyền không xem nội dung đối tượng qua link |
| Nguồn | PDF BRD-18; ops.alert |


## POOL. Đặt xe dùng chung và tài sản phụ

| Thuộc tính | Đặc tả |
| --- | --- |
| Giai đoạn / bằng chứng | G3; ĐX |
| Tác nhân | Điều phối / người đặt |
| Tiền điều kiện | Xe/tài sản đủ điều kiện và lịch dùng chung |
| FR-POOL-01 — Luồng chính | Đề nghị thời gian → kiểm tra trùng → duyệt → giao → nhận trả → ghi quá hạn |
| FR-POOL-02 — Quy tắc / ngoại lệ | Không cho reservation confirmed chồng khoảng cùng xe; thiết bị/lốp có mã và lịch gắn riêng; Quá giờ trả cảnh báo và tác động lịch sau; reservation không thay thế biên bản giao xe |
| FR-POOL-03 — Dữ liệu / đầu ra | reservation_id,vehicle_id,start_at,end_at,actual_return_at,equipment_id,tire_id; cung cấp danh sách/chi tiết/lịch sử theo quyền |
| Điều kiện sau | Giao dịch thành công lưu đầy đủ dữ liệu và audit; thất bại không để trạng thái ghi dở. Với đọc báo cáo: trả dữ liệu cùng metadata nhất quán. |
| Tiêu chí chấp nhận | Hai booking tranh cùng khung chỉ một confirmed; lịch sử tài sản không mất khi tháo |
| Nguồn | PDF BRD-02/04 |


## MOB. Tác nghiệp di động và offline

| Thuộc tính | Đặc tả |
| --- | --- |
| Giai đoạn / bằng chứng | G3; ĐX |
| Tác nhân | Tài xế / kỹ thuật viên |
| Tiền điều kiện | Có identity và giới hạn dữ liệu offline được duyệt |
| FR-MOB-01 — Luồng chính | Tải nhiệm vụ → quét QR → làm kiểm tra/báo lỗi → lưu nháp → đồng bộ → xử lý xung đột |
| FR-MOB-02 — Quy tắc / ngoại lệ | Client-generated ID và idempotency; sync recheck quyền; file ảnh có checksum; không cache credential vận hành; Quyền bị thu hồi trước sync: từ chối hoặc quarantine có hướng dẫn; không âm thầm mất biên bản |
| FR-MOB-03 — Dữ liệu / đầu ra | client_record_id,sync_status,device_id,local_created_at,server_version; cung cấp danh sách/chi tiết/lịch sử theo quyền |
| Điều kiện sau | Giao dịch thành công lưu đầy đủ dữ liệu và audit; thất bại không để trạng thái ghi dở. Với đọc báo cáo: trả dữ liệu cùng metadata nhất quán. |
| Tiêu chí chấp nhận | Đồng bộ lặp không trùng; xung đột có lựa chọn và audit; dữ liệu cục bộ được bảo vệ |
| Nguồn | PDF BRD-20; thiết kế mới |


## 25. Liên kết với 20 nhóm trong PDF Fleetio

| PDF | Phân hệ thiết kế | Điều chỉnh cho xe điện |
| --- | --- | --- |
| 01 | VEH | Phân biệt owner/holder/manager, loại ô tô/xe máy, serial pin |
| 02 | POOL/BAT | Thiết bị/lốp G3; pin là miền riêng |
| 03 | DRV/ASN | driver_id khác user_account_id |
| 04 | POOL | G3, không áp booking lên dữ liệu giao xe hiện có |
| 05 | TEL/TRP | Chuẩn hóa raw, ODO và định danh thiết bị |
| 06 | CHG | Ưu tiên sạc điện, kWh và đối soát |
| 07 | INS | SOC và kiểm tra an toàn xe điện |
| 08 | ISS/OPS | Tách sự cố xe với error case phần mềm |
| 09 | MNT | Ngưỡng ngày/km; pin theo chính sách riêng |
| 10–11 | WO | Phiếu và lịch sử không đếm chi phí trùng |
| 12–13 | INV | Kho/PO G2 |
| 14 | WAR | Bảo hành xe và pin |
| 15 | CST | Tiền tệ, TCO, chi phí/km |
| 16 | RPT/INT | Snapshot, revision, scope và chất lượng |
| 17 | ORG/IAM | Tenant đa cấp, SELF_ONLY, DENY |
| 18 | NTF | Alert nội bộ khác thông báo khách hàng |
| 19 | INT | Nguồn chủ dữ liệu và idempotency |
| 20 | MOB | Offline G3 |

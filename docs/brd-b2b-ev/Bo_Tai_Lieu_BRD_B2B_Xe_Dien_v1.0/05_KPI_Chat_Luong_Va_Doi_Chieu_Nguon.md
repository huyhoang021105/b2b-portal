# KPI, chất lượng dữ liệu và đối chiếu nguồn

Phiên bản: 1.0 · Ngày: 22/10/2026 · Trạng thái: Dự thảo đầy đủ để thẩm định nghiệp vụ

## 1. Kết quả khảo sát thực tế

| Kiểm tra | Kết quả | Diễn giải |
| --- | --- | --- |
| Số xe / tài xế / phân công | 168 / 304 / 214 | Ảnh dữ liệu UAT, không phải capacity production |
| Vehicle status | {'OPERATIONAL': 165, 'MAINTENANCE': 2, 'RETIRED': 1} | Enum quan sát không thay schema |
| Driver status | {'ACTIVE': 301, 'TERMINATED': 1, 'SUSPENDED': 2} | Kiểm tra kết hợp active/hiệu lực |
| Assignment không có xe trong file | 0 | Thiếu tham chiếu cần đối soát, không tạo xe giả |
| Assignment không có driver trong file | 0 | File extract có thể thiếu phạm vi, cần nguồn master |
| ID xe vượt JS safe integer | 168 | Client/Excel phải bảo toàn độ chính xác |
| VIN không dài 17 ký tự | 6 | Không tự loại toàn bộ legacy VIN |
| Xe thiếu biển số | 166 | Cho phép báo cáo theo ID/VIN |
| Driver không có tài khoản portal | 304 | Không join phân công bắt buộc user_account |
| Vehicle ID trùng | 0 | Khóa extract |
| Driver ID trùng | 0 | Khóa extract |

| Dataset / file | Số bản ghi | SHA-256 |
| --- | --- | --- |
| datauat/b2b_portal_biz_asset_assignment.json | 214 | 5c001e0dad61930f0626306fa00b16eff0870542bac338e1407178d26d6715f7 |
| datauat/b2b_portal_biz_driver.json | 304 | 66711f7e4b179cf6ea0771d4bd1bdaf1632b348130bb003fcfefc68387e0b1ba |
| datauat/b2b_portal_biz_vehicle.json | 168 | 97ff3bb1080af969942491e8d8fe634c2db5678dcca70e20422d6ccca2e546f6 |
| telemetry_sample (2)/b2b_portal_biz_odometer_daily.json | 4276 | f371025a5c863635358584be3db4861446318e7076acdf2986b43ab16b79aa9d |
| telemetry_sample (2)/b2b_portal_biz_trip.json | 4710 | 9f6478586584b381dfbf7452ebcc46def35096e9468c5266b4aa998d616513f6 |
| telemetry_sample (2)/b2b_portal_biz_vehicle_battery_telemetry.json | 163 | 30f25a4850956a57ef240ee1bb4b6de5c9b355272d9763a46f84bd2c8422be83 |
| telemetry_sample (2)/b2b_portal_telemetry_device_map.json | 168 | 372f9023e5d8324c9ed60022a1eed3816cba0daee32816e446de4d83cd288923 |
| telemetry_sample (2)/ground_truth/edge_cases.json | object | bbbbccb4aa48e0c539e9b668dec0a85e8682837feb0c12f2093e67bc3edf0937 |
| telemetry_sample (2)/ground_truth/telemetry_daily_rollup_expected.json | 622 | d9b68da4c3c01b4708ef10dc3c0598f0bca2e45d284af024c4ad9cf16c124ecc |
| telemetry_sample (2)/ground_truth/telemetry_daily_snapshot_expected.json | 4276 | 0825d53186c911b6615bc4977ba2d94912f2e29798c40e013de01b693e46b822 |
| telemetry_sample (2)/raw/telemetry_raw_2026-10-01.jsonl | 18720 | 87ae7572a92d5139a9c93e6e20a16c74f78b6afe29018c825bf25bb3df4275a9 |

Raw message counts: Package1=8640, EntireCar1=8640, GPSINFO1=1440.

Trạng thái ground truth snapshot: {'MISSING': 150, 'OK': 4079, 'PARTIAL': 4, 'STALE': 43}. Thư mục mẫu tự mô tả là dữ liệu tự sinh seed 20261009. Ba file UAT là dữ liệu nguồn tham chiếu; không khẳng định sạch, đầy đủ hoặc có thể dùng công khai. Manifest kiểm tra đúng phiên bản file, không xác nhận tính đúng nghiệp vụ.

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

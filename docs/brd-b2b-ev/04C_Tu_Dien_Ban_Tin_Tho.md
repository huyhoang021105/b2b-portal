# Từ điển trường bản tin telemetry thô

Phiên bản: 1.0 · Ngày: 22/10/2026 · Trạng thái: Dự thảo đầy đủ để thẩm định nghiệp vụ

## 1. Phạm vi

Mọi field payload xuất hiện ở ba message_type trong 18.720 dòng sample. Hệ số chỉ xác nhận từ generate_telemetry.py đi kèm, không thay thế ICD/protobuf/firmware nhà cung cấp. GPS có trường batch/list; cấu trúc con cần đọc schema nguồn, không ép thành một tọa độ duy nhất. Envelope raw gồm message_type (string bắt buộc), received_at (timestamp bắt buộc), payload (object bắt buộc). Mô hình production bổ sung schema_version, source, trace và quarantine theo tài liệu 07.

## 2. Danh mục

| Message | Field | Kiểu JSON | Chuyển đổi sample | Đơn vị / ý nghĩa | Bằng chứng |
| --- | --- | --- | --- | --- | --- |
| EntireCar1 | charger_cccv_timeout | int | Chưa xác nhận; theo generator/protocol | mã/giá trị nguồn | DL: telemetry sample generator; CXN protocol production |
| EntireCar1 | charger_current | int | Chia 10 | A; dương sạc, âm xả trong sample | DL: telemetry sample generator; CXN protocol production |
| EntireCar1 | charger_fast_mode | int | Chưa xác nhận; theo generator/protocol | mã/giá trị nguồn | DL: telemetry sample generator; CXN protocol production |
| EntireCar1 | charger_hw_version | str | Chưa xác nhận; theo generator/protocol | mã/giá trị nguồn | DL: telemetry sample generator; CXN protocol production |
| EntireCar1 | charger_manufacture_date | str | Chưa xác nhận; theo generator/protocol | mã/giá trị nguồn | DL: telemetry sample generator; CXN protocol production |
| EntireCar1 | charger_over_current | int | Không scale | Cờ/mức lỗi; cần bảng mã firmware | DL: telemetry sample generator; CXN protocol production |
| EntireCar1 | charger_over_temp | int | Không scale | Cờ/mức lỗi; cần bảng mã firmware | DL: telemetry sample generator; CXN protocol production |
| EntireCar1 | charger_over_voltage | int | Không scale | Cờ/mức lỗi; cần bảng mã firmware | DL: telemetry sample generator; CXN protocol production |
| EntireCar1 | charger_precharge_timeout | int | Chưa xác nhận; theo generator/protocol | mã/giá trị nguồn | DL: telemetry sample generator; CXN protocol production |
| EntireCar1 | charger_reverse_polarity | int | Chưa xác nhận; theo generator/protocol | mã/giá trị nguồn | DL: telemetry sample generator; CXN protocol production |
| EntireCar1 | charger_run_mode | int | Chưa xác nhận; theo generator/protocol | mã/giá trị nguồn | DL: telemetry sample generator; CXN protocol production |
| EntireCar1 | charger_serial_number | str | Chưa xác nhận; theo generator/protocol | mã/giá trị nguồn | DL: telemetry sample generator; CXN protocol production |
| EntireCar1 | charger_short_circuit | int | Chưa xác nhận; theo generator/protocol | mã/giá trị nguồn | DL: telemetry sample generator; CXN protocol production |
| EntireCar1 | charger_sw_version | str | Chưa xác nhận; theo generator/protocol | mã/giá trị nguồn | DL: telemetry sample generator; CXN protocol production |
| EntireCar1 | charger_temp | int | Chia 10 | °C | DL: telemetry sample generator; CXN protocol production |
| EntireCar1 | charger_voltage | int | Chia 10 | V | DL: telemetry sample generator; CXN protocol production |
| EntireCar1 | dcdc_statusErrlvl1 | int | Không scale | Cờ/mức lỗi; cần bảng mã firmware | DL: telemetry sample generator; CXN protocol production |
| EntireCar1 | dcdc_statusErrlvl2 | int | Không scale | Cờ/mức lỗi; cần bảng mã firmware | DL: telemetry sample generator; CXN protocol production |
| EntireCar1 | dcdc_statusErrlvl3 | int | Không scale | Cờ/mức lỗi; cần bảng mã firmware | DL: telemetry sample generator; CXN protocol production |
| EntireCar1 | dcdc_stautsDiagTopPriorResult | int | Không scale | Cờ/mức lỗi; cần bảng mã firmware | DL: telemetry sample generator; CXN protocol production |
| EntireCar1 | fault_check_scu_model | int | Không scale | Cờ/mức lỗi; cần bảng mã firmware | DL: telemetry sample generator; CXN protocol production |
| EntireCar1 | fault_eeprom | int | Không scale | Cờ/mức lỗi; cần bảng mã firmware | DL: telemetry sample generator; CXN protocol production |
| EntireCar1 | fault_hall | int | Không scale | Cờ/mức lỗi; cần bảng mã firmware | DL: telemetry sample generator; CXN protocol production |
| EntireCar1 | fault_over_current | int | Không scale | Cờ/mức lỗi; cần bảng mã firmware | DL: telemetry sample generator; CXN protocol production |
| EntireCar1 | fault_over_heat | int | Không scale | Cờ/mức lỗi; cần bảng mã firmware | DL: telemetry sample generator; CXN protocol production |
| EntireCar1 | fault_over_voltage | int | Không scale | Cờ/mức lỗi; cần bảng mã firmware | DL: telemetry sample generator; CXN protocol production |
| EntireCar1 | fault_self_check | int | Không scale | Cờ/mức lỗi; cần bảng mã firmware | DL: telemetry sample generator; CXN protocol production |
| EntireCar1 | fault_short_mcu | int | Không scale | Cờ/mức lỗi; cần bảng mã firmware | DL: telemetry sample generator; CXN protocol production |
| EntireCar1 | fault_short_motor | int | Không scale | Cờ/mức lỗi; cần bảng mã firmware | DL: telemetry sample generator; CXN protocol production |
| EntireCar1 | fault_stalling | int | Không scale | Cờ/mức lỗi; cần bảng mã firmware | DL: telemetry sample generator; CXN protocol production |
| EntireCar1 | fault_temp_sensor | int | Không scale | Cờ/mức lỗi; cần bảng mã firmware | DL: telemetry sample generator; CXN protocol production |
| EntireCar1 | fault_throttle | int | Không scale | Cờ/mức lỗi; cần bảng mã firmware | DL: telemetry sample generator; CXN protocol production |
| EntireCar1 | fault_under_voltage | int | Không scale | Cờ/mức lỗi; cần bảng mã firmware | DL: telemetry sample generator; CXN protocol production |
| EntireCar1 | hmi_fail_canmcu | int | Không scale | Cờ/mức lỗi; cần bảng mã firmware | DL: telemetry sample generator; CXN protocol production |
| EntireCar1 | hmi_hw_version | str | Chưa xác nhận; theo generator/protocol | mã/giá trị nguồn | DL: telemetry sample generator; CXN protocol production |
| EntireCar1 | hmi_sw_version | str | Chưa xác nhận; theo generator/protocol | mã/giá trị nguồn | DL: telemetry sample generator; CXN protocol production |
| EntireCar1 | mcu_boot_version | str | Chưa xác nhận; theo generator/protocol | mã/giá trị nguồn | DL: telemetry sample generator; CXN protocol production |
| EntireCar1 | mcu_hw_version | str | Chưa xác nhận; theo generator/protocol | mã/giá trị nguồn | DL: telemetry sample generator; CXN protocol production |
| EntireCar1 | mcu_manufacture_date | str | Chưa xác nhận; theo generator/protocol | mã/giá trị nguồn | DL: telemetry sample generator; CXN protocol production |
| EntireCar1 | mcu_serial_number | str | Chưa xác nhận; theo generator/protocol | mã/giá trị nguồn | DL: telemetry sample generator; CXN protocol production |
| EntireCar1 | mcu_sw_version | str | Chưa xác nhận; theo generator/protocol | mã/giá trị nguồn | DL: telemetry sample generator; CXN protocol production |
| EntireCar1 | mcu_temp | int | Chia 10 | °C | DL: telemetry sample generator; CXN protocol production |
| EntireCar1 | module_4g_sw_version | str | Chưa xác nhận; theo generator/protocol | mã/giá trị nguồn | DL: telemetry sample generator; CXN protocol production |
| EntireCar1 | motor_temp | int | Chia 10 | °C | DL: telemetry sample generator; CXN protocol production |
| EntireCar1 | scu_block_vehicle | int | Không scale | Cờ/mức lỗi; cần bảng mã firmware | DL: telemetry sample generator; CXN protocol production |
| EntireCar1 | scu_block_vehicle_sig | int | Không scale | Cờ/mức lỗi; cần bảng mã firmware | DL: telemetry sample generator; CXN protocol production |
| EntireCar1 | scu_fail_gps | int | Không scale | Cờ/mức lỗi; cần bảng mã firmware | DL: telemetry sample generator; CXN protocol production |
| EntireCar1 | scu_fail_hmi | int | Không scale | Cờ/mức lỗi; cần bảng mã firmware | DL: telemetry sample generator; CXN protocol production |
| EntireCar1 | scu_fail_mcu | int | Không scale | Cờ/mức lỗi; cần bảng mã firmware | DL: telemetry sample generator; CXN protocol production |
| EntireCar1 | scu_fail_server | int | Không scale | Cờ/mức lỗi; cần bảng mã firmware | DL: telemetry sample generator; CXN protocol production |
| EntireCar1 | scu_setwarning_block | int | Không scale | Cờ/mức lỗi; cần bảng mã firmware | DL: telemetry sample generator; CXN protocol production |
| EntireCar1 | timestamp | int | Epoch giây | UTC Instant; ngày +07 riêng | DL: telemetry sample generator; CXN protocol production |
| EntireCar1 | vehicle_ev_status | int | Chưa xác nhận; theo generator/protocol | mã/giá trị nguồn | DL: telemetry sample generator; CXN protocol production |
| EntireCar1 | vehicle_odo | int | Chia 10 | km | DL: telemetry sample generator; CXN protocol production |
| EntireCar1 | vehicle_speed | int | Chia 10 | km/h | DL: telemetry sample generator; CXN protocol production |
| EntireCar1 | vehicle_sport_mode | int | Chưa xác nhận; theo generator/protocol | mã/giá trị nguồn | DL: telemetry sample generator; CXN protocol production |
| EntireCar1 | vehicle_trip | int | Chia 10 | km | DL: telemetry sample generator; CXN protocol production |
| EntireCar1 | vin | str | Giữ chuỗi | định danh; không cast số | DL: telemetry sample generator; CXN protocol production |
| GPSINFO1 | points | list | Chưa xác nhận; theo generator/protocol | mã/giá trị nguồn | DL: telemetry sample generator; CXN protocol production |
| GPSINFO1 | vin | str | Giữ chuỗi | định danh; không cast số | DL: telemetry sample generator; CXN protocol production |
| Package1 | charge_energy | int | Chưa xác nhận; theo generator/protocol | mã/giá trị nguồn | DL: telemetry sample generator; CXN protocol production |
| Package1 | chg_cim | int | Không scale | Cờ/mức lỗi; cần bảng mã firmware | DL: telemetry sample generator; CXN protocol production |
| Package1 | cycle_count | int | Chưa xác nhận; theo generator/protocol | mã/giá trị nguồn | DL: telemetry sample generator; CXN protocol production |
| Package1 | disable_internal_lock | int | Chưa xác nhận; theo generator/protocol | mã/giá trị nguồn | DL: telemetry sample generator; CXN protocol production |
| Package1 | discharge_energy | int | Chưa xác nhận; theo generator/protocol | mã/giá trị nguồn | DL: telemetry sample generator; CXN protocol production |
| Package1 | external_short_protect | int | Không scale | Cờ/mức lỗi; cần bảng mã firmware | DL: telemetry sample generator; CXN protocol production |
| Package1 | hardware_version | str | Chưa xác nhận; theo generator/protocol | mã/giá trị nguồn | DL: telemetry sample generator; CXN protocol production |
| Package1 | imei | str | Giữ chuỗi | định danh; không cast số | DL: telemetry sample generator; CXN protocol production |
| Package1 | latitude | float | Giữ nguyên | độ thập phân | DL: telemetry sample generator; CXN protocol production |
| Package1 | longitude | float | Giữ nguyên | độ thập phân | DL: telemetry sample generator; CXN protocol production |
| Package1 | main_fet_over_temp | int | Chưa xác nhận; theo generator/protocol | mã/giá trị nguồn | DL: telemetry sample generator; CXN protocol production |
| Package1 | max_cell_pos | int | Chưa xác nhận; theo generator/protocol | mã/giá trị nguồn | DL: telemetry sample generator; CXN protocol production |
| Package1 | max_cell_temp | int | Chia 10 | °C | DL: telemetry sample generator; CXN protocol production |
| Package1 | max_cell_voltage | int | Giữ nguyên | mV | DL: telemetry sample generator; CXN protocol production |
| Package1 | min_cell_pos | int | Chưa xác nhận; theo generator/protocol | mã/giá trị nguồn | DL: telemetry sample generator; CXN protocol production |
| Package1 | min_cell_temp | int | Chia 10 | °C | DL: telemetry sample generator; CXN protocol production |
| Package1 | min_cell_voltage | int | Giữ nguyên | mV | DL: telemetry sample generator; CXN protocol production |
| Package1 | occp | int | Không scale | Cờ/mức lỗi; cần bảng mã firmware | DL: telemetry sample generator; CXN protocol production |
| Package1 | octp | int | Không scale | Cờ/mức lỗi; cần bảng mã firmware | DL: telemetry sample generator; CXN protocol production |
| Package1 | odcp | int | Không scale | Cờ/mức lỗi; cần bảng mã firmware | DL: telemetry sample generator; CXN protocol production |
| Package1 | odtp | int | Không scale | Cờ/mức lỗi; cần bảng mã firmware | DL: telemetry sample generator; CXN protocol production |
| Package1 | ovp | int | Không scale | Cờ/mức lỗi; cần bảng mã firmware | DL: telemetry sample generator; CXN protocol production |
| Package1 | pack_ovp | int | Không scale | Cờ/mức lỗi; cần bảng mã firmware | DL: telemetry sample generator; CXN protocol production |
| Package1 | pack_uvp | int | Không scale | Cờ/mức lỗi; cần bảng mã firmware | DL: telemetry sample generator; CXN protocol production |
| Package1 | pre_fet_current | int | Chưa xác nhận; theo generator/protocol | mã/giá trị nguồn | DL: telemetry sample generator; CXN protocol production |
| Package1 | rated_capacity | int | Chưa xác nhận; theo generator/protocol | mã/giá trị nguồn | DL: telemetry sample generator; CXN protocol production |
| Package1 | rest_cim | int | Không scale | Cờ/mức lỗi; cần bảng mã firmware | DL: telemetry sample generator; CXN protocol production |
| Package1 | soc | int | Chia 10 | % | DL: telemetry sample generator; CXN protocol production |
| Package1 | software_version | str | Chưa xác nhận; theo generator/protocol | mã/giá trị nguồn | DL: telemetry sample generator; CXN protocol production |
| Package1 | soh | int | Chia 10 | % | DL: telemetry sample generator; CXN protocol production |
| Package1 | sts_diag_cell_top_prior | int | Chưa xác nhận; theo generator/protocol | mã/giá trị nguồn | DL: telemetry sample generator; CXN protocol production |
| Package1 | tim | int | Không scale | Cờ/mức lỗi; cần bảng mã firmware | DL: telemetry sample generator; CXN protocol production |
| Package1 | timestamp | int | Epoch giây | UTC Instant; ngày +07 riêng | DL: telemetry sample generator; CXN protocol production |
| Package1 | total_current | int | Chia 10 | A; dương sạc, âm xả trong sample | DL: telemetry sample generator; CXN protocol production |
| Package1 | total_voltage | int | Chia 10 | V | DL: telemetry sample generator; CXN protocol production |
| Package1 | uctp | int | Không scale | Cờ/mức lỗi; cần bảng mã firmware | DL: telemetry sample generator; CXN protocol production |
| Package1 | udtp | int | Không scale | Cờ/mức lỗi; cần bảng mã firmware | DL: telemetry sample generator; CXN protocol production |
| Package1 | uvp | int | Không scale | Cờ/mức lỗi; cần bảng mã firmware | DL: telemetry sample generator; CXN protocol production |
| GPSINFO1 | points[].timestamp | int | Epoch giây | UTC Instant | DL: generator sample; CXN protocol production |
| GPSINFO1 | points[].longitude | float | Giữ nguyên | độ, −180..180 | DL: generator sample; CXN protocol production |
| GPSINFO1 | points[].latitude | float | Giữ nguyên | độ, −90..90 | DL: generator sample; CXN protocol production |
| GPSINFO1 | points[].vehicle_speed | int | Chia 10 | km/h | DL: generator sample; CXN protocol production |

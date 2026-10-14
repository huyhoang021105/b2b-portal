# Cập nhật dữ liệu demo và hai dashboard J2 trên UAT

Đích người dùng xác nhận: `b2b-report.cloudcpo.net` là site demo/UAT.
Cửa sổ đề xuất tại 14/10/2026: **14/09–13/10/2026**, đủ 30 ngày đóng theo +07.
Không đổi ngày của benchmark, ground truth hay raw event cũ để giả thành dữ liệu mới.

## Trạng thái chuẩn bị

- Dashboard và bộ demo 7 ngày đã kiểm tra local; source được bàn giao qua MR
  Grafana tuần 5. Bộ demo 30 ngày và triển khai UAT chưa thực hiện.
- `bench/refresh_local_dashboard_demo.py` phụ thuộc Docker/container/ingest URL local,
  hiện cố định 7 ngày. Không copy script này vào cluster để chạy trực tiếp.
- CI trong repo có verify Java/Python; cần DevOps xác nhận luồng build/release UAT.
  Dockerfile backend chỉ chứa jar, không chứa thư mục provisioning Grafana.

## 1. Hoàn thiện và nghiệm thu bộ demo 30 ngày

Chuẩn bị loader chạy được trong Job nội bộ, nhận from/to/scope/marker và credential
qua Secret. Không dùng dump DB local hoặc đưa credential vào Git/ConfigMap/log.
Request dùng generator biến thiên theo giờ/ngày/tenant; case có đủ trạng thái và
P1/P2/P3, ghi rõ là fixture SYNTHETIC, không phải lịch sử thao tác thật.

Telemetry phải ghép đúng Fleet vehicle/tenant **của từng ngày**, giữ latest revision,
lineage và version. Không kéo nguyên snapshot một ngày sang cả tháng. Khi khoảng mới
giao ngày đã build nhưng thiếu raw Telemetry, cần correction/rebuild có kiểm soát;
chỉ nối từ max(snapshot_date)+1 sẽ không lấp được các ngày trống đã có rollup.

Trước khi nạp phải kiểm kê marker demo cũ và chọn cách cô lập/thay thế batch demo
thuộc loader. Không cộng chồng v1/v2/v3 cho cùng ngày/tenant. Giữ backup và danh sách
row/event thuộc từng batch; không sửa dữ liệu ngoài batch đã được chốt.

Nghiệm thu trên stack riêng: đủ 30 ngày, không timestamp tương lai, rerun không
trùng; metric khớp SQL/Fleet, scope cha/con/đối chiếu, NULL và ngày thiếu đúng;
dashboard kiểm tra 24 giờ/7 ngày/30 ngày. Nếu demo alert, bổ sung riêng tình huống
vượt ngưỡng rồi phục hồi: request >=100/giờ/scope/component/route, P1 quá hạn,
Telemetry MISSING đủ sample và ngày build. Dữ liệu dashboard thường chưa đủ gate này.

## 2. Đưa source qua review và CI

Lần bàn giao Grafana này gom dashboard, kiểm thử, demo local 7 ngày và runbook vào
một MR theo yêu cầu người dùng ngày 14/10/2026, không áp dụng giới hạn diff 400 dòng.
Commit `w5: ...`, MR title tiếng Anh, đủ năm mục chuẩn. Loader 30 ngày cần task riêng
sau khi thống nhất nguồn Fleet với J1. Ghi commit/image digest khi phát hành.

## 3. Bàn giao DevOps triển khai

1. Kiểm tra DB/schema/image UAT thực tế, marker và volume hiện có; sao lưu trước ghi.
2. Nếu dùng engine alert tuần 5, deploy backend đã có rule và migration tương ứng
   (source hiện tới V27). Giữ V1/B1 lịch sử, không repair checksum hàng loạt.
   Mặc định giữ scheduler/alert/MV tắt đến khi nghiệm thu riêng.
3. Cập nhật hai JSON trong `grafana/provisioning/dashboards/`, giữ nguyên UID và
   datasource `PostgreSQL-B2B`. Mount/provision bằng cơ chế deploy Grafana thực tế.
4. Chạy loader bằng Job một lần trong cluster, credential writer riêng;
   Grafana dùng role chỉ đọc. Chốt batch/window/marker trước khi chạy.
5. Chạy các job cần thiết theo thứ tự Fleet -> Telemetry và đối soát lineage/version.
   Không bật cron/backfill toàn lịch sử để thay cho lần nạp đã giới hạn.
6. Kiểm tra trên URL UAT: ngày mới nhất 13/10, đúng số liệu/tenant/tỷ trọng,
   công thức chênh lệch, hình đường và trạng thái/ưu tiên; lưu log, count và checksum.

## Khôi phục

Lưu bản JSON/provisioning và image digest trước release. Nếu dashboard lỗi, phục hồi
đúng bản provisioning cũ. Nếu loader lỗi, dừng Job và điều tra batch qua marker/
manifest; không reset DB. Khôi phục/xóa batch chỉ theo phạm vi đã được duyệt và backup.

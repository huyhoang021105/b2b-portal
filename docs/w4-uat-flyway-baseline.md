# B1 cho database riêng của b2b-report trên UAT

UAT dùng chung RDS instance với b2b-portal-app nhưng khác database. User `b2b_report` không có CREATEROLE hoặc quyền chuyển ownership sang `b2b_portal`. V1 đã merge được giữ nguyên; không repair checksum hoặc thay owner trên DB local/demo.

## Đóng gói và hành vi Flyway

Task Gradle `generateReportBaseline` sinh `build/generated-report-baseline/db/migration/B1__source_schemas.sql` từ V1 gốc. `processResources` đưa B1 vào classpath; `bootJar` chứa cả B1 và V1. Dockerfile hiện chạy bootJar nên cũng đóng gói B1; runner chỉ cần JDK, không cần Python để sinh SQL.

Nếu chạy Flyway CLI riêng, locations phải lấy bộ SQL đã build có B1; trỏ chỉ vào src/main/resources/db/migration vẫn dùng V1 gốc và không có B1.

B1 giữ cấu trúc V1 và chỉ loại 65 lệnh OWNER, khối tạo 4 role, 70 GRANT tới portal_* và toàn bộ policy `ura_casbin_loader_select_policy`. Không bỏ riêng TO vì sẽ mở policy USING (true) cho PUBLIC khi RLS bật. Các role có sẵn trên RDS không bị xóa hoặc sửa. Object nguồn/report mới thuộc user chạy migration.

Hash V1, số statement loại và hash B1 đều được kiểm tra khi build. B1 đã triển khai cũng là migration bất biến; thay đổi tiếp theo phải dùng phiên bản baseline/migration mới, không sửa generator để thay nội dung B1.

| Database | Hành vi |
|---|---|
| Mới, chưa có history | Chạy B1 rồi các V2 trở đi; bản hiện tại kết thúc V21. |
| V1 thất bại, history 0 dòng, schema nguồn không tồn tại | Chạy B1 rồi các V2 trở đi, không cần repair. |
| Đã chạy V1 | Bỏ qua B1; validate checksum V1 cũ và tiếp tục migration pending như trước. |

Đây là SQL baseline migration B1, không phải lệnh Flyway baseline hay cấu hình baseline-version=21. Không đánh dấu V21 đã chạy để bỏ qua việc tạo schema thực.

## Bàn giao DevOps

Admin đã xác nhận DB UAT có history 0 dòng, chưa có sáu schema identity/authz/biz/ops/telemetry/rpt và chỉ có extension plpgsql. Dùng image build từ commit chứa task B1; giữ Flyway enabled và credential `b2b_report`, không cấp role b2b_portal hoặc CREATEROLE cho app.

Migration user cần CONNECT/CREATE trên database và USAGE/CREATE trên schema public để tạo history, type và extension ltree; schema mới do user này tạo. Nếu RDS hạn chế extension, admin cài ltree trong đúng DB report. Các quyền này giới hạn theo database; không sửa các role/ACL của DB portal.

Sau startup, kiểm tra history version 1 có type SQL_BASELINE, các migration sau SUCCESS tới V21; object nguồn/report thuộc user migration, health/ready UP. Lưu startup log và history làm bằng chứng UAT. Local test không thay thế xác nhận deploy trên RDS thực.

## Kiểm thử PostgreSQL riêng

```bash
TESTCONTAINERS_RYUK_DISABLED=true TESTCONTAINERS_HOST_OVERRIDE=127.0.0.2 \
W4_TEST_NETWORK=NETWORK_TEST_RIENG ./gradlew test --tests '*ReportBaselineIntegrationTest'
```

Host override/network phải phù hợp Docker daemon của môi trường; ở máy có WARP dùng subnet test riêng, không ngắt WARP. Test kiểm tra user NOSUPERUSER/NOCREATEROLE/NOCREATEDB, không có role membership; retry lỗi V1 với transaction rollback; history/data/role của DB đã chạy V1 giữ nguyên; cấu trúc cột giữa hai đường migrate tương đương; B1 và V1 nằm trong jar deploy.

Nghiệm thu local 09/10/2026 trên develop `05b90dc`: 189 test Java và 8 Python pass, không skip; cả hai startup app.jar với user hạn quyền lên health/ready. Ba ca B1 pass gồm DB mới, retry V1 lỗi, và DB cũ giữ nguyên history/checksum/data cùng cấu trúc cột. Report/log được lưu trong build/w4-verification/uat-baseline ngoài Git.

Cơ chế lựa chọn script theo [Flyway baseline migrations](https://documentation.red-gate.com/flyway/flyway-concepts/migrations/baseline-migrations). Không phát sinh V22 hoặc thay các migration V1–V21.

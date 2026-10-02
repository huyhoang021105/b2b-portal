# 008 — Các job theo ngày của J1 tuần 3

- **Trạng thái:** Đã chốt (J1), chờ J2 review phần D1, D2, D7
- **Ngày:** 2026-09-30
- **Căn cứ:** decision 006 mục 4 (định nghĩa chỉ số) và mục 6 (`ops.job_run_log`), decision 007 (bản tin `vehicle.state.changed`), `docs/plan-w3.md`

## Bối cảnh

Tuần 3 J1 phải viết các job biến dữ liệu mock (bản tin xe và bảng nguồn) thành 4 bảng `rpt.*`, khớp đáp án 30 ngày (2026-08-24 → 2026-09-22). Toàn bộ dữ liệu là mock, không có dữ liệu thật. Các quyết định dưới đây đóng những chỗ contract còn bỏ ngỏ.

## Quyết định

| # | Quyết định | Lý do |
|---|---|---|
| D1 | Snapshot xe đọc từ **`ops.ingest_event`**: lấy bản tin `vehicle.state.changed` cuối cùng có `occurred_at < (D+1) 00:00 +07:00`; trùng `occurred_at` thì `event_id` lớn hơn thắng | `biz.vehicle` không có lịch sử, không dựng lại được trạng thái ngày cũ (decision 006 mục 4, decision 007) |
| D2 | Driver, user, membership, role và log đăng nhập mock do **generator sinh**, nạp vào DB bằng **migration seed** (`ON CONFLICT DO NOTHING`), cùng cách J2 làm với V13 | Dữ liệu là mock; một cách seed duy nhất cho cả hai track |
| D3 | Partition `rpt.vehicle_daily_snapshot` theo tháng bằng **migration tạo lại bảng**, có guard "bảng còn rỗng" như V7/V9 | Postgres không chuyển được bảng thường sang bảng partition |
| D4 | `last_login_at` và `logged_in_7d_count` lấy từ `ops.audit_log` với `action = 'LOGIN'` (`LOGIN_FAILED` không tính) | Nguồn không có cột `last_login_at`; generator sinh log đăng nhập |
| D5 | Job được gọi từ test, cộng một **runner chạy một lần khi khởi động**, bật bằng property (mặc định tắt) để có dữ liệu demo cho Grafana | Lập lịch tự động và endpoint thuộc tuần 4 |
| D6 | `total_drivers` = driver có hiệu lực tại D trong scope; `drivers_active` = trong số đó có `status = 'ACTIVE'`; `drivers_unassigned` = trong số đó không gắn xe nào trong snapshot D | Contract chưa định nghĩa; đáp án của generator tính theo đúng định nghĩa này |
| D7 | Số migration dùng **số trống kế tiếp** (V14 trở đi) và báo J2 trước khi merge | Tránh trùng số migration giữa hai track |

"Có hiệu lực tại D" (D6, và membership/role ở Phase 5) nghĩa là `effective_from < (D+1) 00:00 +07:00` và (`effective_until` là NULL hoặc `effective_until >= (D+1) 00:00 +07:00`), tức là còn hiệu lực ở cuối ngày D theo giờ Việt Nam.

## Hạ tầng chung cho mọi job (Phase 1)

- **`JobRunRecorder`** (port, `shared.application.port`) + **`PostgresJobRunRecorder`** (adapter): `start(jobName, date) → runId`, `succeed(runId, rows)`, `fail(runId, message)`.
  - Mỗi lệnh tự commit ngay (không nằm trong transaction của job), để job lỗi giữa chừng vẫn còn dòng `RUNNING`/`FAILED` trong log.
  - `succeed`/`fail` chỉ chuyển được dòng đang `RUNNING`; chuyển lần hai là lỗi lập trình và ném `IllegalStateException`.
  - Thông báo lỗi đi qua `JobFailureMessage.of(e)`: tên class của nguyên nhân gốc + **dòng đầu tiên** của message, tối đa 200 ký tự. Postgres để giá trị dữ liệu ở dòng `Detail:` phía sau, nên dòng này bị bỏ. Không ghi payload bản tin vào log.
- **`DimTenantRefreshService`** (`job_name = dim_tenant_refresh`): upsert `identity.tenant` → `rpt.dim_tenant` (SCD loại 1).
  - Chỉ ghi dòng thật sự khác (`IS DISTINCT FROM`), nên chạy lại không làm đổi `updated_at`. `records_processed` = số dòng được thêm hoặc sửa.
  - Không xoá dòng dim khi tenant biến mất ở nguồn: tenant ở nguồn xoá mềm (`active = false`), và snapshot cũ vẫn tham chiếu `tenant_id`.
- **`rpt.dim_date`** mở rộng ra 2020-01-01 → 2035-12-31 (V14). `iso_week` là tuần ISO 8601 (`EXTRACT(WEEK)`), nên 2021-01-01 thuộc tuần 53 và 2024-12-30 thuộc tuần 1; `year` vẫn là năm dương lịch.

## Job snapshot xe (Phase 3)

`BuildVehicleDailySnapshotService` (`job_name = fleet_vehicle_snapshot`): đọc bản tin (D1) → so với snapshot D-1 (`SnapshotDiff`, decision 006 mục 4) → ghi → `job_run_log`.

- **Thiếu D-1:** nếu chưa từng có lần chạy SUCCESS nào trước D thì D là ngày đầu (`is_new = false`, `unassigned_days` bắt đầu từ 0). Nếu đã có lịch sử mà ngày SUCCESS gần nhất không phải D-1 thì job **FAILED** ("missing snapshot for D-1"), vì tính tiếp sẽ sai `is_new`/`unassigned_days` mà không ai biết.
- **Chạy lại ngày D:** xoá cả ngày D rồi ghi lại trong **một transaction**. Xe biến mất sau khi có bản tin đến muộn không còn sót lại; ghi lỗi thì ngày D cũ giữ nguyên. Chạy lại D không tự tính lại D+1… (backfill là việc tuần 4).
- **Tenant không có trong `dim_tenant`:** job **FAILED**, message nêu `vehicle_id`. Không bỏ qua âm thầm, vì như vậy rollup J1 sẽ lệch với J2 mà không có dấu vết.
- Bản tin có `status` lạ bị loại **trước** khi chọn bản tin cuối, nên không che mất trạng thái hợp lệ trước nó.
- `org_display_name`, `driver_display` lấy tên **hiện tại** ở nguồn (nguồn không có lịch sử tên).

## Job rollup và runner (Phase 4)

`BuildFleetDailyRollupService` (`job_name = fleet_daily_rollup`): một câu `INSERT … SELECT` trên `rpt.vehicle_daily_snapshot`, mỗi node của `dim_tenant` một dòng (node 0 xe có dòng toàn số 0), kèm 3 cột driver theo D6.

- **Thiếu snapshot ngày D:** job **FAILED**. Rollup một ngày chưa chụp sẽ ghi toàn số 0, nhìn như "hôm đó không có xe".
- **Ghi:** xoá cả ngày D rồi ghi lại trong một transaction, cùng cách với job snapshot.
- **API `/reports/fleet-overview` đọc bảng `rpt.fleet_daily_rollup` đã lưu**, không tính lại lúc gọi. API, Grafana và J2 cùng đọc một nguồn. Ngày chưa chạy job thì API trả danh sách rỗng.
- **`active_rate` = `operational_count / total_vehicles`**, tính ở API (4 chữ số thập phân), `null` khi `total_vehicles = 0`. Không lưu trong bảng.
- **Runner (D5):** service `jobs` trong docker-compose, chạy sau khi `client` đẩy xong bản tin: refresh `dim_tenant`, rồi mỗi ngày trong `[JOBS_RUN_FROM, JOBS_RUN_TO]` chạy snapshot → rollup, xong thì thoát (`JOBS_RUN_EXIT=true`). Job nào lỗi thì container thoát với mã khác 0. Bean job chỉ được tạo khi có `jobs.run.from`, nên process API không bị ảnh hưởng.
- Dashboard Grafana fleet lọc `scope_path = 'vn'` (trước đây lấy một node bất kỳ).

## Job org snapshot (Phase 5a)

`BuildOrgDailySnapshotService` (`job_name = org_daily_snapshot`): một câu `INSERT … SELECT` theo đúng mục "Organization" bên dưới, xoá rồi ghi lại cả ngày trong một transaction.

- Cần **snapshot xe ngày D** đã SUCCESS (vì `vehicle_count`), nếu không thì FAILED. `vehicle_count` đếm thẳng từ `rpt.vehicle_daily_snapshot` dưới `root_tenant_path`, không phụ thuộc job rollup. Test bất biến kiểm tra nó bằng `total_vehicles` của rollup tại root.
- `is_new` so với org snapshot D-1, cùng quy tắc với snapshot xe: chưa từng chạy thì D là ngày đầu (`false`); đã có lịch sử mà thiếu D-1 thì FAILED.
- Runner chạy mỗi ngày theo thứ tự: snapshot xe → rollup → org.

## Job user snapshot (Phase 5b)

`BuildUserDailySnapshotService` (`job_name = user_daily_snapshot`): một câu `INSERT … SELECT` theo mục "User" bên dưới, xoá rồi ghi lại cả ngày trong một transaction.

- **Không cần ngày trước hay job khác:** không có cột nào so với D-1, không đọc output của job khác, nên ngày nào cũng build độc lập được, theo thứ tự nào cũng được.
- Chỉ lưu tên miền email (PII). `role_codes` sắp xếp `COLLATE "C"`, không phụ thuộc locale của DB.
- Test chéo: số user theo org trong `user_daily_snapshot` = `user_count`/`active_user_count` của `org_daily_snapshot`, mọi ngày.
- Runner chạy mỗi ngày: snapshot xe → rollup → org → user.

**Chạy lại một ngày cũ (snapshot xe, rollup, org):** các cột so với ngày trước (`is_new`, `status_changed`, `unassigned_days`, `added_*`/`removed_*`) của các ngày **sau** D đã được tính từ dữ liệu cũ của D và không tự tính lại. Muốn số đúng thì chạy lại từ D đến hết khoảng ngày (`JOBS_RUN_FROM=D`). Runner mặc định luôn chạy lại toàn bộ khoảng ngày theo thứ tự. Tự động tính lại các ngày sau là phần backfill của tuần 4.

## Partition và index (Phase 6)

- **V17:** `rpt.vehicle_daily_snapshot` partition theo tháng (2026-08 → 2027-12, cộng `DEFAULT`). Dữ liệu có sẵn được **chép sang bảng mới** trong cùng transaction (không cần bảng rỗng như V7/V9). Cột, ràng buộc và index giữ nguyên V7 + V11. Tạo trước partition các tháng sau là việc tuần 4. **Bẫy:** khi `DEFAULT` đã có dòng của một tháng thì không tạo được partition cho tháng đó nữa, phải detach `DEFAULT`, chuyển dòng sang partition mới rồi attach lại; vì vậy phải tạo partition **trước** khi tháng bắt đầu.
- **V18** (bảng của J2, migration riêng để J2 review): chỉ một **BRIN** trên `occurred_at`. Index partial + expression cho câu `DISTINCT ON` của job snapshot đã đo và **bỏ**: planner không dùng nó, và phép ép kiểu khi INSERT sẽ làm ingest trả 500 với `vehicle_id` không phải số.
- Bằng chứng và cách đọc: `docs/explain-w3-j1.md`.

## Sau khi ghép với develop (review cuối tuần 3)

- **Runner** chạy cả job của J2, theo thứ tự decision 006 §5.2: snapshot xe → rollup fleet → snapshot telemetry → rollup telemetry → org → user. Job J2 được gọi với `runId = null` để tự ghi `job_run_log`.
- **Service `jobs`** dùng lại image của `app` (`image: b2b-intern-app`), không build lần hai.
- Mỗi job J1 có **interface use case** ở `application/port` (`BuildVehicleDailySnapshotUseCase`, …); runner phụ thuộc vào interface. Tên job nằm ở `shared.application.JobNames`, nên identityreport không còn import use case của fleet.
- **Vì sao logic rollup/org/user nằm trong SQL ở adapter, không ở domain:** đây là phép đếm theo **tập** trên hàng nghìn dòng mỗi ngày (`INSERT … SELECT` một câu, chạy trong DB). Kéo từng dòng lên Java để đếm sẽ chậm và lặp lại logic join. Quy tắc nghiệp vụ được ghi ở decision này và khoá bằng golden test so từng dòng. Riêng phần so sánh với D-1 của snapshot xe (`SnapshotDiff`) là quy tắc trên từng xe, nên nằm ở domain và có unit test.
- V18 không còn phụ thuộc vào việc ingest kiểm tra `vehicle_id`, nên merge được độc lập. Kiểm tra payload ở ingest (422, decision 007 §6) vẫn là việc J2 đã nhận.

## Dữ liệu mock và đáp án (Phase 2)

Sinh bởi `client-generator/fleet_generator.py` và `client-generator/identity_generator.py`, cùng `--seed 42`. Chạy lại cùng seed ra đúng từng byte.

| File | Nội dung |
|---|---|
| `ground_truth_vehicle_snapshot.csv` | Đáp án `rpt.vehicle_daily_snapshot` đủ 30 ngày. Thêm `branch_path`, `has_active_driver`, `organization_id` ở cuối dòng |
| `seed_reference.sql` = migration **V15** | 400 driver (id 5001..5400), 90 user, membership, role, log đăng nhập, org 13; sửa `created_at`/`tax_code`/`industry`/`is_b2b` của org 11/12 |
| `ground_truth_identity.json` | `fleet_daily_rollup_drivers` (3 cột driver × 210 dòng), `org_daily_snapshot`, `user_daily_snapshot`, và `scenarios` |

Nguồn không có lịch sử cho phần lớn cột (tên, email, `active`, `status`), nên **cột tĩnh lấy giá trị hiện tại cho mọi ngày** (SCD loại 1, cùng giới hạn với decision 005 Q1). Chỉ các cột thời gian mới làm số liệu đổi theo ngày. Mọi mốc "tại D" là cuối ngày D: `end(D) = (D+1) 00:00 +07:00`.

**Driver (D6):**
- Có hiệu lực tại D: `effective_from < end(D)` và (`effective_until` NULL hoặc `>= end(D)`).
- Thuộc scope khi `COALESCE(branch_path, owning_tenant_path) <@ scope`. `owning_tenant_path` là node gốc DNVT (REGION); `branch_path` là chi nhánh, có thể NULL.
- `drivers_unassigned`: không phải `driver_id` của xe nào trong snapshot D (xét mọi xe, không chỉ xe cùng scope).

**User (`user_daily_snapshot`), mỗi user có `created_at < end(D)`:**
- Membership chính tại D: `is_primary` và `active_from < end(D)` và (`active_until` NULL hoặc `>= end(D)`). Không xét `status`. Nếu có nhiều dòng thì lấy `active_from` lớn nhất, rồi `id` lớn nhất.
- `tenant_path`, `organization_id` lấy theo tenant của membership đó. Không có membership thì cả hai là NULL. `membership_status` lấy nguyên `status` hiện tại (có thể là `EXPIRED` cho những ngày trước khi đổi tenant).
- `email_domain = lower(split_part(email, '@', 2))`. Email NULL hoặc không có `@` thì NULL.
- `role_codes`: role có `effective_from < end(D)`, (`effective_until` NULL hoặc `>= end(D)`), (`revoked_at` NULL hoặc `>= end(D)`). Loại trùng, sắp xếp `COLLATE "C"`. Không có role thì mảng rỗng.
- `scope_mode`: mức rộng nhất trong các role hiệu lực (`GLOBAL` > `SELF_AND_CHILDREN` > `SELF_ONLY`), NULL khi không có role.
- `first_login_at`: giá trị nguồn nếu `< end(D)`, ngược lại NULL. `last_login_at`: `max(created_at)` của `LOGIN` `< end(D)`. `days_since_login = D − ngày(+07) của last_login_at`.

**Organization (`org_daily_snapshot`), mỗi org có `created_at < end(D)`:**
- `root_tenant_path`: node của org có cha không thuộc org; NULL nếu org chưa có tenant. `tenant_count`, `branch_count`: đếm tenant của org (tĩnh).
- `vehicle_count`: số xe trong snapshot D có path `<@ root_tenant_path`, 0 khi root NULL. Bằng `total_vehicles` của rollup tại root.
- `driver_count`: driver hiệu lực tại D có `organization_id` = org.
- `user_count`, `active_user_count`, `never_logged_in_count`: đếm trên các dòng `user_daily_snapshot` ngày D có `organization_id` = org (theo `account_active`, `first_login_at IS NULL`).
- `logged_in_7d_count`: trong số đó, user có `LOGIN` trong `[start(D−6), end(D))`. Có dữ liệu nên **không còn NULL** như decision 005 Q3.
- `is_b2b` = `organization.is_b2b`; `org_active` = `organization.active`; `is_new` như snapshot xe (ngày đầu = `false`).

## Hệ quả

- Job nào cũng ghi `ops.job_run_log` theo cùng một vòng đời `RUNNING → SUCCESS | FAILED`, nên rollup có thể kiểm "ngày mốc đã chạy thành công chưa" (decision 006 mục 6).
- D3 cần xoá và tạo lại bảng; theo CLAUDE.md phải được đồng ý trước. Đã được J1 đồng ý khi duyệt plan tuần 3.
- Migration seed (D2) không sửa được sau khi merge, nên phải chốt generator trước khi tạo migration.

# Kế hoạch Tuần 4 (05/10 – 09/10/2026) — B2B Reporting (J1 & J2)

> **Trọng tâm:** Chạy lại không sai, điều phối nhiều instance, dữ liệu muộn, phục hồi sau sự cố và Web Portal MVP.  
> **Baseline:** Commit `a327388` của `develop`; đây là snapshot đã commit, không bao gồm thay đổi chưa commit trong workspace.  
> **Trạng thái:** Kế hoạch triển khai và tiêu chí nghiệm thu; chưa khẳng định các test, benchmark hoặc PR Tuần 4 đã hoàn thành.  

Chi tiết UI/API và checklist phối hợp J1/J2: [frontend.md](../frontend.md). Phạm vi, lịch và nghiệm thu Tuần 4 lấy plan này làm chuẩn; cập nhật đồng thời hai tài liệu khi thay đổi.

## 1. Mục tiêu và hiện trạng

### 1.1. Kết quả bắt buộc

1. Trên PostgreSQL thật, chạy cùng job **3 lần tổng cộng** trên cùng tập nguồn, ngày nghiệp vụ và cấu hình: tập khóa grain, số dòng và các giá trị nghiệp vụ không đổi; khớp ground truth.
2. Hai container cùng trigger: chỉ một execution đi vào đoạn ghi được bảo vệ; scheduler, backfill và replay không ghi chồng lên các bảng phụ thuộc.
3. Telemetry ngày D nhận tại D+1 tạo revision mới của **D**, giữ nguyên revision cũ; replay cùng event không sinh thêm revision; rollup D được tính lại và có log nguyên nhân.
4. Error case có API cập nhật được xác thực, SLA theo cấu hình, audit cùng transaction; sự kiện mới và replay được phân biệt để không đếm trùng hoặc reopen sai.
5. Backfill có quyền riêng, audit, log từng job/ngày, lineage và cách tiếp tục sau lỗi. J1 có test xe xóa/tạo lại cùng ID và chuỗi `unassigned_days`.
6. Có bằng chứng kill batch giữa lúc ghi và kill ingest khi có tải; phục hồi cho kết quả đúng, B1 mất 0/trùng 0 trong DB, test đối chiếu J1–J2 xanh.
7. Hoàn thành Web Portal MVP chỉ đọc với Fleet KPI, khối Telemetry và bảng ca lỗi, kết nối API thật. Dựng khung/API client/proxy từ Thứ Ba–Thứ Tư; chiều Thứ Năm hoàn thiện UI và diễn tập luồng dữ liệu muộn, nghiệm thu trước demo Thứ Sáu.

### 1.2. Phần đã có trên `develop`

| Hạng mục | Đã có tại `a327388` | Việc còn cần làm |
|---|---|---|
| Request hourly rollup | Upsert theo `(bucket_hour, component, route_template, error_category)`; recompute từ `ops.request_log`. | Test PostgreSQL thật; log job và ghi `job_run_id` vào kết quả; xử lý rollback/cạnh tranh. Cột `job_run_id` đã có ở V16, SQL ghi chưa sử dụng. |
| Telemetry rollup | Upsert theo `(snapshot_date, scope_path)`; đọc `DISTINCT ON (vehicle_id) ORDER BY vehicle_id, revision DESC` trong ngày chọn. | Nối luồng dữ liệu muộn với snapshot và rebuild D; test đầy đủ pipeline. |
| Vehicle/Fleet/Org/User của J1 | Thay dữ liệu từng ngày bằng DELETE + INSERT trong transaction; có golden test và test chạy lại. | Mở rộng thành 3 lần; test kill/cạnh tranh, lineage, xe xóa/tạo lại và backfill chuỗi ngày. |
| Telemetry snapshot | Grain `(snapshot_date, vehicle_id, revision)`; revision lấy từ payload, cùng revision còn bị UPDATE; lọc ngày bằng `occurred_at`. | Contract ngày đo/nhận, cấp revision an toàn, giữ lịch sử bất biến và dedup replay. |
| Error case | Enum đủ 6 trạng thái; `withOccurrence()` tăng count và reopen ca đóng; schema có `due_at`, partial unique index cho fingerprint đang mở. | Luồng tiêu thụ event, dedup bền vững, API chuyển trạng thái, SLA và audit; xử lý reopen/concurrent update. Chưa có helper tên `reopen()`. |
| Scheduler/ShedLock | Chưa có dependency, lock provider, bảng lock hay scheduled trigger. Job J1 chỉ được đăng ký khi có `jobs.run.from`. | Tách đăng ký usecase khỏi one-shot runner; thêm adapter scheduler/lock, cấu hình 2 replica. |
| Backfill | `DailyJobsRunner` chạy dải ngày theo thứ tự, dừng khi lỗi. | API nội bộ có quyền, audit, kiểm tra D−1, resume và phạm vi cascade. |
| Benchmark/client | Ingest dedup bằng `event_id`; client bench gửi một lần; aggregator coi duplicate response là bất thường. | Retry cùng event, phân biệt attempt/event, sửa aggregator và lưu bằng chứng outage. |
| Kiểm thử liên track | Có `FleetTelemetryReconciliationTest` chạy DB thật; `CrossReconciliationIntegrationTest` đối chiếu file ground truth. | Chạy lại sau replay/backfill/recovery; không dùng test đọc JSON để thay test kết quả thực trong DB. |
| Coverage/UI | Chưa có JaCoCo gate, ứng dụng frontend hoặc service `web` trên baseline. | Thêm gate coverage; triển khai UI chỉ đọc, kiểm tra API/proxy và build frontend. |

**Quy tắc idempotency:** So sánh theo grain và các cột nghiệp vụ. Metadata thực thi như `job_run_id`, `updated_at`, số lần chạy trong `job_run_log` có thể đổi; revision lịch sử bất biến giữ cả lineage gốc. Upsert ghi metric đã tính lại, không cộng dồn p50/p95/p99 hoặc count cũ. Chưa khẳng định cơ chế nào nhanh hơn khi chưa đo. J1 tiếp tục DELETE + INSERT trong transaction; không đổi sang upsert chỉ để đồng nhất.

## 2. Các quyết định kỹ thuật phải triển khai nhất quán

### 2.1. Điều phối pipeline và ShedLock

```mermaid
flowchart TD
    Client["Client: event_id ổn định, retry có backoff"] --> Ingest["Ingest replicas"]
    Ingest --> Raw[("ops.ingest_event")]
    Cron["Scheduler trên 2 replicas"] --> Gate["Adapter lấy khóa ghi chung"]
    API["Backfill / replay nội bộ có quyền"] --> Gate
    Runner["One-shot jobs runner"] --> Gate
    Gate <--> Lock[("ops.shedlock")]
    Gate --> Pipeline["Pipeline theo ngày tăng dần"]
    Raw --> Pipeline
    RequestLog[("ops.request_log")] --> Pipeline
    Pipeline --> Reports[("rpt.*")]
    Pipeline --> RunLog[("ops.job_run_log: commit riêng")]
    API --> CommandAudit[("Audit lệnh backfill")]
    ErrorAPI["PATCH error case có quyền"] --> ErrorTx["Transaction: trạng thái + audit"]
    ErrorTx --> Cases[("ops.error_case + audit log")]
    Reports --> Grafana["Grafana :3000"]
    Reports --> ReportAPI["REST report APIs"]
    ReportAPI --> Portal["Web Portal MVP chỉ đọc :3001"]
```

- J2 làm adapter scheduler và lock provider; J1 cung cấp usecase/thứ tự phụ thuộc. Dependency Spring/ShedLock nằm ở adapter/bootstrap, không đưa annotation vào domain hoặc application core. Tách bean job khỏi điều kiện chỉ dành cho `DailyJobsRunner` để scheduler gọi được qua Spring proxy.
- Tuần 4 dùng **một khóa ghi chung `report-write-pipeline`** cho scheduler, one-shot runner, replay, telemetry rebuild và backfill ghi các bảng liên quan. Lấy khóa một lần ở entry point điều phối; không lồng các lock trùng tên. Đổi sang khóa theo ngày/job chỉ sau khi chứng minh không có phụ thuộc chéo.
- Cron dự kiến `0 0 2 * * *`, zone `Asia/Ho_Chi_Minh`, build D−1. Thứ tự mỗi ngày: `dim_tenant refresh → vehicle snapshot → fleet rollup → telemetry snapshot → telemetry rollup → org snapshot → user snapshot`. Đây là thứ tự vận hành; không khẳng định Org/User phụ thuộc nghiệp vụ vào telemetry. Request hourly rollup là nhánh riêng đọc `ops.request_log`, không mặc định đọc raw ingest.
- `lockAtMostFor=10m`, `lockAtLeastFor=30s` là **giá trị khởi đầu cần đo**. Provider dùng giờ DB (`usingDbTime()`). Ghi runtime lớn nhất và biên an toàn trong decision; budget của toàn execution được khóa phải nhỏ hơn lease. Backfill dài cần chia chunk hoặc điều chỉnh lease trước khi chạy, không để job vượt lease.
- Lease hết hạn tính từ lúc lấy khóa, không phải 10 phút sau khi container chết. Khóa hết hạn chỉ cho phép lần chạy tiếp theo lấy khóa; không tự resume hay bảo đảm exactly-once. `lockAtLeastFor` tính từ lúc lấy khóa, hạn chế trigger gần nhau; không thay thế dedup/replay an toàn.
- Scheduler bị tranh khóa ghi nhận skip và thử lại có backoff trong cửa sổ cấu hình (dự kiến 30 phút). Retry phải phân biệt lần đã commit với lần chưa hoàn tất; một lần chạy lại hợp lệ không làm sai số liệu. API bị tranh khóa trả `409`, không báo thành công giả.
- Kill owner: không xóa lock còn hiệu lực để chạy sớm. Resume sau khi xác nhận owner cũ đã chết và hết lease; bản ghi `RUNNING` bỏ dở được đối soát, đánh dấu `FAILED` với lý do recovery trước khi mở run mới. Không đánh dấu mọi run cũ là lỗi chỉ dựa vào tuổi khi vẫn có owner hoạt động.

Nguồn hành vi khóa: [ShedLock README](https://github.com/lukas-krecan/ShedLock#behavior).

### 2.2. Môi trường 2 replica và kiểm thử kill

- Tạo **`compose.w4-test.yml` riêng** để test, project name `b2b-w4-test`, dùng DB/volume riêng. Service `app` không có `container_name`, không publish cố định host port; truy cập từ client trong network test hoặc qua proxy test. Ingest và scheduler có thể bật/tắt độc lập bằng config.
- Lệnh dự kiến sau khi file được triển khai: `docker compose -p b2b-w4-test -f compose.w4-test.yml up -d --build --scale app=2`. Kiểm tra config đã render và xác nhận có 2 container trước khi test. Không giả định file override tự xóa được `container_name`/port của compose gốc.
- Lưu container ID, owner lock, trigger timestamp và số execution vào artifact. Trong test tranh khóa, giữ execution đầu trong đoạn được khóa cho tới khi replica thứ hai thử lấy; không dựa vào hai lệnh gọi tuần tự.
- Kill batch container của stack test khi có marker đã ghi khoảng 40% trong **transaction chưa commit**. Xác minh ngày/step đang ghi rollback về dữ liệu trước đó. Các ngày/step đã commit được giữ lại; không cam kết rollback cả pipeline nhiều ngày.
- Kill ingest theo hai kịch bản: một replica chết (availability) và endpoint nhận tin tạm ngừng hoàn toàn rồi restart (recovery). Không gọi kết quả của riêng kịch bản đầu là bằng chứng đã retry qua outage toàn phần.

### 2.3. Contract telemetry muộn và revision

1. Ngày nghiệp vụ D suy từ **`occurred_at` của phép đo** theo `Asia/Ho_Chi_Minh`; thời điểm tiếp nhận do server ghi `ops.ingest_event.created_at`. Không suy D từ thời điểm nhận, revision hoặc UUID event.
2. Sửa generator: bản tin correction cho D vẫn mang `occurred_at` thuộc D; test kiểm soát thời điểm gửi/clock ở D+1. Nếu có `measurement_date` trong payload thì phải khớp ngày suy từ `occurred_at`, sai trả `422`. Payload `revision` cũ chỉ là thông tin nguồn, không tự quyết định revision DB.
3. Dùng quy tắc chọn/aggregate bản tin ổn định cho một xe/ngày; tie-break có thứ tự rõ ràng. Xử lý nhiều ping khác nhau cùng xe/ngày trước khi ghi, tránh một INSERT upsert chứa nhiều dòng cùng grain. Late detection cần nhìn thời điểm nhận/checkpoint, không chỉ query lại ngày hiện tại.
4. Revision đầu là 1. Khi dữ liệu kết quả thay đổi do correction mới đã chấp nhận, cấp `max(revision)+1` dưới transaction/khóa xe-ngày; ràng buộc unique là lớp bảo vệ cuối. Revision 2 là kịch bản đầu tiên, không phải giá trị cố định cho mọi correction. Hai worker cùng correction không được tạo hai revision; correction mới không thay đổi kết quả không sinh revision vô ích.
5. Revision đã commit chỉ đọc: không UPDATE/DELETE để replay/backfill. Snapshot mới, dấu đã xử lý correction/checkpoint và lineage được commit nhất quán. Khóa chung pipeline bảo vệ các rebuild được điều phối; dedup event phải bền vững qua restart.
6. Sau khi snapshot mới commit, rebuild rollup D. Nếu bước rollup lỗi, recovery dùng lại revision đã có rồi tính rollup; không tạo revision 3 cho cùng correction. Ghi `job_run_log.metadata` gồm lý do `late_telemetry`, ngày D, revision/event tham chiếu; mở rộng port recorder hiện tại để ghi metadata, không chỉ thêm một dòng console log.
7. Test qua ingest → snapshot → rollup: D và D+1 gần ranh giới timezone, replay event, hai correction liên tiếp, nhiều ping cùng grain, hai worker, kill sau snapshot commit/trước rollup. Assert nội dung và lineage revision 1 nguyên vẹn, chỉ có revision mới cần thiết, rollup lấy bản cao nhất của đúng D.

### 2.4. Error case, quyền cập nhật và SLA

- API chuẩn cho repo: `PATCH /reports/error-cases/{id}`, body gồm `status`, `assignee_user_id`, `resolution_note`; actor lấy từ principal đã xác thực, không tin `actor_id` gửi từ client.
- Phạm vi Tuần 4 là **API vận hành nội bộ**. Dùng credential riêng từ env/secret cho quyền `ERROR_CASE_WRITE` và `BACKFILL`; server ánh xạ credential → principal/capability. Header chỉ là nơi mang credential, không phải bằng chứng quyền. Thiếu/sai credential trả `401`, không đủ capability trả `403`; config thiếu thì đóng quyền ghi. Không hard-code hoặc log token; không đưa credential nội bộ vào frontend. SSO/RBAC khách hàng để roadmap riêng.
- Chốt transition matrix trong decision: `NEW → ACKNOWLEDGED/IN_PROGRESS/RESOLVED/WONT_FIX`; `ACKNOWLEDGED → IN_PROGRESS/RESOLVED/WONT_FIX`; `IN_PROGRESS → RESOLVED/WONT_FIX`; `REOPENED → ACKNOWLEDGED/IN_PROGRESS/RESOLVED/WONT_FIX`. `RESOLVED/WONT_FIX → REOPENED` chỉ do sự kiện mới hợp lệ. Trạng thái giống hiện tại là no-op; thay assignee/note vẫn được audit nếu giá trị thay đổi. Transition không hợp lệ trả `409`.
- Lock hàng/version khi cập nhật. Status, assignee/note và audit commit cùng transaction ở adapter; lỗi audit phải rollback status. Retry command có request ID ổn định không tạo audit trùng. Audit lưu actor, before/after, thời điểm, trace/request ID; nguồn business metadata được kiểm tra và che PII.
- Bổ sung consumer cho `ops.error`: hiện `ErrorCaseDetector` chưa được gọi từ luồng ingest thực. Dấu đã xử lý `event_id` và cập nhật count/case nằm trong cùng transaction. Fingerprint dùng để gộp nguyên nhân, không thay thế dedup event. Replay không tăng count; sự kiện mới cùng fingerprint của ca đóng mới reopen, giữ count và lịch sử trước đó. Repository phải tìm được ca đóng cần reopen và bảo đảm không có hai ca mở cùng fingerprint.
- Outbox: `FAILED` chỉ tạo case khi hết retry budget. Quy ước dự kiến: `retry_count` là số retry đã thất bại, `max_retries` lấy từ config (mặc định 3), exhausted khi `retry_count >= max_retries`. Adapter nguồn phải ánh xạ đúng định nghĩa này; test `max−1`, `max`, `max+1`, retry thành công và replay. Không áp dụng bộ lọc Outbox lên mọi `ops.error` source.
- SLA P1/P2/P3 = 4/24/72 **giờ làm việc**, lấy từ config, timezone/lịch theo tenant. Fixture dùng T2–T6, 09:00–12:00 và 13:00–17:00, không có ngày nghỉ bổ sung; đây là lịch test, không mặc định là lịch doanh nghiệp. Lịch tenant thực phải cấu hình rõ; thiếu lịch thì lỗi cấu hình, không âm thầm cộng giờ liên tục.
- `due_at` khởi tạo từ first occurrence; replay/occurrence trong ca đang mở không kéo dài hạn. Reopen bắt đầu SLA cycle mới theo thời điểm nhận sự kiện mới; audit giữ hạn cũ. Test qua giờ nghỉ, cuối tuần, timezone khác, concurrent update và reopen bảo toàn count.

### 2.5. Backfill, lineage và cascade

- API nội bộ: `POST /internal/jobs/{job}/backfill`, body `{ "from": "YYYY-MM-DD", "to": "YYYY-MM-DD" }`, header `Idempotency-Key`. Allowlist job/pipeline được hỗ trợ; kiểm tra quyền `BACKFILL`, ngày hợp lệ, `from <= to`, tối đa 30 ngày/request theo config. Credential không có quyền bị từ chối trước khi ghi dữ liệu.
- Tuần 4 xử lý đồng bộ trong budget nhỏ hơn lock lease; trả `200` với operation ID, các job/ngày/run ID và trạng thái khi xong, `422` cho input/range/budget không hợp lệ, `409` khi đang chạy hoặc idempotency key trùng nhưng khác body, `503` cho lỗi tạm thời. Lưu tiến trình/audit bền vững; timeout hoặc mất kết nối client không được coi như đã hoàn tất. Chưa cam kết queue/API bất đồng bộ trong phạm vi này.
- Audit yêu cầu backfill gồm principal, job, range, request ID, trạng thái, run ID và trace ID; không log secret. Cùng idempotency key/body trả kết quả đã hoàn thành hoặc resume operation lỗi sau khi owner cũ hết hiệu lực; lệnh rebuild mới dùng key mới. Chặn hai request cùng key chạy đồng thời.
- Dải ngày chạy tăng dần, một transaction theo job/ngày, ghi `job_run_log` riêng từng step. J1 kiểm tra snapshot D−1; không tự tạo số 0 khi thiếu. Nếu D−1 thiếu, trả lỗi chỉ rõ ngày cần build trước; người vận hành chọn range mở rộng. Resume mở run mới cho step lỗi, giữ lineage ngày/step đã commit.
- Sửa dữ liệu xe lịch sử: plan cascade phải tính lại chuỗi snapshot từ ngày sửa tới ngày cuối đã build trong phạm vi bị ảnh hưởng, rồi các fleet/org/telemetry rollup phụ thuộc; không giới hạn máy móc ở D hoặc D+7 vì `unassigned_days` có thể lan dài hơn. Hiển thị expanded range trong response/audit; nếu vượt giới hạn, trả `422` kèm range cần chia chunk, không âm thầm bỏ ngày phụ thuộc. Telemetry correction thuần túy chỉ rebuild D nếu không có metric liên ngày phụ thuộc.
- Mọi dòng mới/được rebuild có lineage đúng **job step run ID**; giữ `job_run_id` gốc của revision lịch sử không bị sửa. Request rollup cần truyền run ID vào SQL đã có cột, không tạo cột lặp. `dim_tenant` dùng log refresh; liên kết consumer event với case/run bằng ledger/audit thay vì sửa grain bảng nguồn.
- J1 có decision và test cho xe xóa giữa kỳ, xe tạo lại cùng ID (`is_new`); backfill 30 ngày với range chồng nhau/resume vẫn cho chuỗi `unassigned_days`, `removed_1d`, biến động D−7 đúng. Log thực thi commit riêng để tồn tại sau rollback dữ liệu; không gộp tất cả log và dữ liệu vào transaction toàn dải.

### 2.6. B1, retry và bằng chứng mất/trùng

- Client tạo manifest tập event ID dự kiến **E**, giữ nguyên ID và payload qua mọi attempt; retry lỗi mạng, timeout, `429`/`5xx` với exponential backoff + jitter và budget cấu hình. `4xx` không retry mù. ACK duplicate hợp lệ sau response bị mất được tính là đã giao event, không phải duplicate dữ liệu.
- Đo tải 60 giây; sau cửa sổ phát tin có thời gian drain/recovery riêng để giao hết pending event (budget test dự kiến 120 giây). Ghi số event, số attempt, ACK unique, retry, pending và recovery time. Hết budget còn pending thì FAIL, không loại pending khỏi mẫu.
- Sửa aggregator đối chiếu **tập ID**, không chỉ số dòng. Với tập DB **B** thuộc run: `lost = |E − B|`, `unexpected = |B − E|`, `duplicate_rows = row_count − distinct_id_count`. PASS khi cả ba bằng 0 và pending/reject cuối cùng bằng 0. Duplicate response không làm tăng `duplicate_rows`. Kiểm tra thêm ACK sau commit trong kịch bản response bị mất.
- Tách `steady_state` và `outage` trong `bench/result-w4.json`; lưu commit, máy, số client/replica, event mix, phát tin/drain time, thời điểm kill/restart, recovery time, throughput và p95. Phân biệt latency từng attempt với latency giao event từ lần đầu đến ACK; không dùng p95 steady-state thay p95 outage.
- So sánh Tuần 2 chỉ khi cùng máy/tải/cấu hình; nếu khác, ghi giới hạn so sánh. Không cam kết p95 giảm khi chưa có thay đổi và phép đo chứng minh.
- Stack benchmark tách khỏi golden dataset vì sự kiện bench có thể làm lệch snapshot/rollup. Lưu lệnh chạy, manifest/digest và kết quả đối soát để tái lập.

### 2.7. Web Portal MVP

- UI là đầu việc Tuần 4: React + TypeScript + Vite, Ant Design; dùng `fetch` wrapper, filter lưu trên URL và nút làm mới thủ công. Chốt DTO/query parameter trên nhánh tích hợp trước khi làm màn hình; các thay đổi API chưa commit phải được review cùng backend. [frontend.md](../frontend.md) dùng để tham khảo thiết kế; phạm vi và lịch Tuần 4 theo mục này.
- **Fleet Overview:** Gọi `GET /reports/fleet-overview?date=YYYY-MM-DD&scope_path=...`, hiển thị KPI tổng xe, trạng thái vận hành/bảo dưỡng/thu hồi và bảng các scope trả về. Chọn đúng dòng scope để tính KPI; không cộng dòng cha với dòng con. Date và scope do người dùng nhập/chọn rõ ràng; ghi ngày báo cáo trên màn hình.
- **Telemetry:** Đặt một khối KPI cạnh Fleet, dùng chung ngày/scope: tổng xe (`vehicles_total`), xe gửi tin (`vehicles_reporting`), tỷ lệ gửi tin (`reporting_rate_pct`) và SoH trung bình (`avg_soh_pct`). Gọi `GET /reports/telemetry-overview?date=YYYY-MM-DD&scope_path=...` theo contract đã chốt trên nhánh tích hợp. Chọn đúng dòng scope, không cộng dòng cha/con hoặc lấy trung bình các tỷ lệ; `reporting_rate_pct` đã là phần trăm nên không nhân thêm 100. Khi tổng xe bằng 0 hoặc SoH null, hiển thị `—` theo từng chỉ số.
- **Chốt contract Telemetry:** Thống nhất contract chính thức trả về mảng trực tiếp `snake_case` (thay vì bọc `{data, meta}` hoặc dùng `camelCase`), nhận cả `date` và `scope_path` tương tự Fleet. UI client xây dựng adapter chuẩn hóa và hỗ trợ fallback nếu chạy trên baseline cũ. UI ghi ngày báo cáo, thời điểm tải dữ liệu riêng; bằng chứng build/revision đọc từ job log/DB.
- **Error Cases:** Gọi `GET /reports/error-cases`, lọc theo `component` mà API đã hỗ trợ; hiển thị severity, status, occurrence count và thời điểm theo DTO thực tế. Chưa gắn bộ lọc ngày/scope của Fleet lên bảng lỗi nếu API không hỗ trợ. Phân trang ở client được ghi rõ nếu server còn trả toàn bộ danh sách.
- Xử lý loading, empty, error và retry; `null` hiển thị `—`, tỷ lệ có mẫu số 0 hiển thị `—`. Danh sách rỗng có thông báo thiếu dữ liệu cho truy vấn; không dựng KPI bằng số 0 khi chưa có dòng báo cáo. Trace ID lấy từ response/header nếu backend trả về để hỗ trợ tra cứu.
- Tuần 4 dùng Vite port 3001 và proxy `/reports` tới backend; README ghi lệnh cài/build/chạy, endpoint proxy và ngày/scope demo đã build. Xác nhận luồng từ browser qua proxy tới API thật. Không đưa credential vận hành vào browser, không có nút đổi trạng thái/backfill/replay trong MVP.
- **Luồng demo dữ liệu muộn:** Chuẩn bị ngày D/scope và fixture correction làm thay đổi SoH hoặc số xe báo tin. Mở Fleet/Telemetry và lưu số liệu trước; dùng script/CLI vận hành riêng gửi correction có `occurred_at` thuộc D, nhận tại D+1 theo clock/fixture của kịch bản; đợi pipeline rebuild D thành công rồi bấm Làm mới. UI phải hiển thị số liệu mới của đúng D/scope; đối chiếu response API/DB và log run. Revision cũ giữ nguyên được chứng minh bằng query/test T4–T5, không suy ra từ KPI trên UI. README ghi lệnh chuẩn bị, gửi correction, đợi job và đối soát; lần diễn tập/reset dùng DB test riêng để tái lập kịch bản.
- Tenant tree động, tự chọn ngày build thành công mới nhất, trend chart, Org/User và đóng gói Nginx/service `web` là backlog Tuần 5. Không coi các API chưa có trong `frontend.md` là điều kiện để hai màn hình MVP hoạt động.

## 3. Phân công và kế hoạch PR

J1 chịu trách nhiệm Vehicle/Fleet/Org/User, cascade J1 và decision xe xóa/tạo lại; chốt Fleet DTO và kiểm tra số liệu UI. J2 chịu trách nhiệm scheduler/lock adapter chung, Telemetry, Error Case, B1 client/aggregator, API vận hành và triển khai frontend. Hai track review chéo contract/migration, kết quả DB và luồng UI; J1 duyệt phần J2 trước Mentor theo quy định.

Mỗi mục dưới đây là **nhóm PR nhỏ**, không phải cam kết gói toàn bộ tính năng trong một PR. Mỗi PR phải có kiểm chứng phù hợp và build được; không đưa endpoint ghi vào sử dụng trước khi quyền/audit sẵn sàng.

| Nhóm | Phạm vi và điểm nghiệm thu | Phụ thuộc |
|---|---|---|
| A — Baseline/test | Chuẩn hóa contract/decision; mở rộng replay DB 3 lần; setup coverage và CI thành PR riêng. | Snapshot `develop` |
| B — Scheduler/lock | Dependency/provider/migration; adapter điều phối; Compose/test hai replica chia PR riêng. | A; thống nhất tên khóa J1–J2 |
| C — Error lifecycle | Transition/SLA config; event ledger/consumer; transaction/audit; quyền/API và integration test chia PR theo lớp. | A; contract event và calendar |
| D — Telemetry muộn | Contract/generator fixture; snapshot immutable và cấp revision; trigger rebuild/metadata; E2E recovery. | A, B; phối hợp schema J1 |
| E — Backfill | Ports/plan cascade; persistence/audit/idempotency key; service; API có quyền; test resume/lineage. | B; C/D tương ứng pipeline gọi |
| F — B1/recovery | Client retry/manifest; aggregator; script kill batch/ingest và artifact. | B, D, E; bắt đầu client từ Thứ Hai |
| G — Web Portal MVP | Chia PR cho scaffold/API client/proxy, Fleet KPI/filter, khối Telemetry, bảng error case/trạng thái UI và hướng dẫn demo dữ liệu muộn. Nghiệm thu T13–T14 trên API thật. | Chốt DTO từ T2–T3; dựng khung T3–T4; dữ liệu demo và correction fixture từ D; mục 2.7 |

- Mỗi PR additions + deletions ≤ 400 dòng, tính cả test/config/docs. Không tự miễn lockfile/fixture; nếu có nhu cầu ngoại lệ phải chốt với Mentor trước PR đó. Artifact lớn không gộp vào PR logic; dùng fixture nhỏ có seed ổn định.
- Đo bằng `git diff --numstat develop...HEAD` hoặc merge-base tương ứng của stacked PR; không dùng biểu thức giả `git diff --stat ... <= 400`. Ghi tổng vào mô tả PR. Nếu quá giới hạn, chia tiếp theo contract, adapter/usecase và tích hợp có test.
- Commit `w4: <mô tả>`, dòng đầu ≤ 72 ký tự. Mô tả đủ **Làm gì / Vì sao / Test thế nào / Còn chưa chắc chỗ nào / Notes (đã hỏi AI những gì)**. Code qua feature branch và PR; không push thẳng `develop/main`.
- Migration mới phải phối hợp số với J1; chưa tự ấn định V19 vì workspace đã có file chưa commit. Không sửa migration đã merge. Chỉ thêm migration cho phần thiếu thực sự; giữ nguyên grain đã chốt.

## 4. Lịch thực hiện và điều kiện chuyển bước

Lịch dưới đây là mục tiêu, không phải bằng chứng hoàn thành. Giờ thi và vấn đáp là lịch dự kiến từ bản kế hoạch; xác nhận với Mentor trước khi dùng làm lịch chính thức.

```mermaid
gantt
    title Tuần 4: backend chịu lỗi và Web Portal MVP
    dateFormat YYYY-MM-DD
    section 05/10
    Contract và replay PostgreSQL 3 lần :2026-10-05, 1d
    Bắt đầu client retry và manifest    :2026-10-05, 1d
    Chốt DTO Fleet Telemetry Error UI  :2026-10-05, 1d
    section 06/10
    Scheduler lock và hai replica      :2026-10-06, 1d
    Lifecycle SLA audit và quyền       :2026-10-06, 1d
    Dựng khung frontend và Vite proxy  :2026-10-06, 1d
    section 07/10
    Revision muộn và backfill resume   :2026-10-07, 1d
    Review chéo và đối chiếu DB        :2026-10-07, 1d
    API client filter và fixture demo :2026-10-07, 1d
    section 08/10
    Chốt kill recovery và B1 buổi sáng :2026-10-08, 1d
    Hoàn thiện Fleet Telemetry Error UI :crit, 2026-10-08, 1d
    Diễn tập correction và refresh UI :2026-10-08, 1d
    section 09/10
    Nghiệm thu UI và demo backend UI   :crit, 2026-10-09, 1d
```

| Ngày | J1 | J2 | Điều kiện nghiệm thu trong ngày |
|---|---|---|---|
| **T2 05/10** | Replay Vehicle/Fleet/Org/User 3 lần; xác định cascade/xe xóa-tạo lại; chốt Fleet DTO/ngày/scope demo. | Replay request/telemetry DB; chốt ngày đo/revision, error event và quyền API; bắt đầu retry/aggregator; chốt DTO Telemetry/Error Case và phiên bản backend cho UI. | Contract/fixtures đã thống nhất; biết gap thực tế; test nghiệp vụ DB có kết quả lưu; DTO/query mẫu đủ cho Fleet, Telemetry và Error Cases. |
| **T3 06/10** | Nối job usecase vào điều phối có khóa; test job/ngày phụ thuộc; review query ngày/scope của frontend. | Scheduler/provider/Compose hai replica; lifecycle/SLA/audit và quyền ghi; kill-smoke sớm; dành 45–60 phút dựng React/TypeScript/Vite, layout và proxy. | Test tranh lock và quyền/audit đạt; frontend chạy ở :3001 và gọi được một API thật qua proxy; không chờ tới T5 mới phát hiện cấu hình container sai. |
| **T4 07/10** | Backfill chuỗi ngày, lineage và test xe xóa/tạo lại; chuẩn bị số liệu Fleet để đối chiếu UI. | Revision D+1 → D qua ingest; backfill có audit/resume; rehearsal B1 có outage; dành 45–60 phút hoàn thiện API client/types/filter URL và lưu response thật; chuẩn bị fixture correction làm đổi KPI Telemetry. | Review chéo 15h dự kiến; DB reconciliation sau replay/backfill đạt; client đọc được cả ba API với đúng DTO; dữ liệu trước/sau correction và lệnh demo sẵn sàng. |
| **T5 08/10 sáng** | Cùng J2 kiểm tra rollback, cascade sau recovery, artifacts. | Chốt kill batch/ingest, B1 manifest đối soát; rehearsal demo. | Backend DoD đạt và artifact có thể tái lập; báo cáo phần chưa đạt trung thực. |
| **T5 13:30–17:30** | Xác minh Fleet/Telemetry cùng ngày/scope với API/DB; review null/mẫu số 0; hỗ trợ đối soát trước/sau correction. | 13:30–14:45 hoàn thiện Fleet KPI/filter; 14:45–15:30 khối Telemetry; 15:30–16:15 bảng ca lỗi; 16:15–17:30 hoàn thiện loading/empty/error, type-check/build, README và diễn tập correction → rebuild → refresh. | Fleet/Telemetry và bảng lỗi chạy ở :3001 với API thật; URL giữ filter; số liệu khớp response; smoke T13 và diễn tập T14 có kết quả lưu. |
| **T6 09/10** | Nghiệm thu số liệu UI, bằng chứng revision và demo backend/UI chung; thi/vấn đáp theo lịch Mentor. | Sửa lỗi UI còn lại, chốt build/README và demo Fleet/Telemetry/Error Cases; thi/vấn đáp theo lịch Mentor. | T13–T14 đạt trước demo; trình bằng chứng thật; chốt việc tồn đọng/Tuần 5 theo kết quả. |

**Nếu trễ:** Giữ khung chiều Thứ Năm cho Fleet/Telemetry và bảng ca lỗi; cắt chart/trang mở rộng và tối ưu hiệu năng bổ sung. Dựng khung/API client/proxy từ T3–T4 để tránh dồn toàn bộ tích hợp vào bốn giờ cuối; nghiệm thu backend và UI vẫn cần bằng chứng riêng. Nếu backend hoặc UI chưa đạt, ghi rõ phần tồn đọng và chốt kế hoạch xử lý với Mentor, không đổi nhãn thành đã hoàn thành.

**Nghiệm thu UI:** Phạm vi theo mục 2.7 và T13–T14. Chạy bằng Vite với port 3001/proxy được ghi trong README; nếu chưa đóng gói service `web`, demo khởi chạy frontend bằng lệnh riêng đã kiểm chứng. Dữ liệu mock chỉ phục vụ phát triển trạng thái giao diện; nghiệm thu dùng response API thật.

## 5. Definition of Done và bằng chứng nộp

Tên test bổ sung dưới đây là phạm vi dự kiến, không khẳng định file/test đã tồn tại trên baseline.

| ID | Kịch bản bắt buộc | Assert và bằng chứng |
|---|---|---|
| T1 | PostgreSQL replay 3 lần trên mọi job liên quan | Cùng grain/count/metric nghiệp vụ; metadata được loại khỏi phép so sánh có chủ đích; raw nguồn giữ nguyên. |
| T2 | Hai container trigger cùng lúc; scheduler tranh với backfill | Chỉ một writer trong critical section; replica còn lại skip/409 theo loại trigger; ảnh/log lock owner và số execution. |
| T3 | Kill batch ở ~40% chưa commit rồi resume | Step đang ghi rollback; step đã commit giữ lại; run bỏ dở được đối soát; kết quả cuối khớp golden và reconciliation. |
| T4 | Telemetry D nhận tại D+1, replay và correction tiếp theo | Revision 1 và lineage giữ nguyên; revision 2 rồi 3 chỉ khi dữ liệu mới thay đổi; rollup đúng D và có metadata lý do. |
| T5 | Hai worker/sự kiện cùng grain; kill giữa snapshot và rollup | Không duplicate revision/overwrite lịch sử; recovery không sinh revision vô ích; không writer cũ commit đè kết quả mới. |
| T6 | Error consumer replay, event mới, reopen và Outbox boundary | Count chính xác, lịch sử giữ lại, một case mở/fingerprint, hết retry mới tạo case. |
| T7 | PATCH state/assignee/note, concurrent update, audit lỗi | Transition matrix đúng; no-op không tạo audit rác; actor từ principal; audit lỗi rollback state; 401/403/409 có test. |
| T8 | SLA config/tenant calendar | P1/P2/P3, giờ nghỉ/cuối tuần/timezone, reopen cycle; không kéo dài due_at do replay. |
| T9 | Backfill range chồng nhau, thiếu D−1, lỗi giữa dải, retry command | Quyền/audit/idempotency key đúng; cascade đủ; lineage job step đúng; resume ra cùng kết quả chạy sạch. |
| T10 | J1 xe xóa/tạo lại cùng ID và backfill 30 ngày | Decision `is_new`; `removed_1d`, D−7 và chuỗi `unassigned_days` đúng ở mọi scope/ngày bị ảnh hưởng. |
| T11 | B1 steady-state và ingest outage có retry | Manifest E so với DB B; lost/unexpected/duplicate_rows/pending cuối = 0; recovery time và latency định nghĩa rõ. |
| T12 | Liên track sau replay/backfill/recovery | `FleetTelemetryReconciliationTest` và golden có DB thật xanh; đủ scope/ngày, không chỉ so file JSON hoặc hai bảng rỗng. |
| T13 | Web Portal MVP: Fleet, Telemetry và Error Cases | Type-check/build thành công; browser gọi API thật qua proxy; Fleet/Telemetry khớp đúng ngày/scope và DTO; reporting rate không nhân 100 hai lần; URL giữ date/scope và component theo màn hình; null/mẫu số 0, empty/loading/error/retry hiển thị đúng; refresh tải lại cả Fleet/Telemetry; bảng lỗi chỉ đọc. Lưu lệnh chạy và ảnh smoke theo README. |
| T14 | Demo UI sau correction muộn ngày D | Fixture làm đổi KPI; ingest correction của D tại D+1 → rebuild D thành công → refresh đúng ngày/scope. KPI trước/sau khớp API/DB, revision cũ và lineage nguyên vẹn theo T4–T5; replay correction không đổi kết quả/sinh revision thừa. Lưu script, event/run ID, ảnh UI trước/sau và query/test đối soát. |

- **Coverage:** Thêm JaCoCo report + verification, chạy trong CI. Gate dự kiến ≥80% line và branch trên code production thuộc phạm vi Tuần 4 (scheduler/lock adapter, backfill, consumer/lifecycle/SLA, telemetry revision); liệt kê phạm vi/package và exclusion DTO/bootstrap thuần cấu hình rõ trong build. Coverage không thay thế T1–T12; CI vẫn phải chạy integration test PostgreSQL thật. ArchUnit tiếp tục xanh.
- **Artifact:** `bench/result-w4.json`; decision về lock/runtime, telemetry revision, lifecycle/calendar và xe xóa/tạo lại; hướng dẫn chạy test/Compose riêng; report test/coverage; audit/log/run ID phục hồi; README frontend, response mẫu đã chốt DTO, script correction và ảnh trước/sau T13–T14. File kết quả chỉ được sinh từ run thực, chưa đo thì ghi chưa có kết quả.
- **Mức Strong:** Theo sổ tay, bổ sung bộ dữ liệu ác ý từ review chéo, ghi tỷ lệ trường hợp chịu được và giới hạn còn sai; đo versioned so với upsert trên cùng workload về runtime/storage/lịch sử. Không tự hứa UI hoặc coverage sẽ bảo đảm điểm Strong/hệ số vấn đáp.
- **Demo 10 phút:** Chuẩn bị image/dependency, seed, revision ban đầu và fixture correction trước; khởi chạy backend/frontend theo README và xác minh dữ liệu ngày D. Dành khoảng 6 phút cho replay, tranh lock, backfill và artifact recovery/B1; 4 phút cho Fleet/Telemetry đúng ngày/scope, correction → rebuild → refresh, bằng chứng revision cũ và bảng ca lỗi lọc component. Kịch bản nhỏ diễn tập để rebuild vừa cửa sổ demo; nếu mất nhiều thời gian, trình artifact trước/sau đã ghi từ run thật cùng lệnh tái lập. Full rebuild/benchmark dài dùng artifact. Thời gian thi/vấn đáp theo xác nhận Mentor.

## 6. Rủi ro và cách xử lý

| Rủi ro | Cách phòng ngừa/kiểm chứng |
|---|---|
| Lease hết khi writer vẫn sống | Đo runtime, cap budget/chunk; kiểm thử owner bị kill và owner chạy lâu; không xem lease là fencing/exactly-once. |
| Khóa từng job nhưng pipeline/backfill vẫn ghi chồng | Khóa ghi chung tại mọi entry point và test tranh scheduler/backfill. |
| Late event vào D+1 hoặc làm mất revision cũ | `occurred_at` là ngày đo, received time riêng; cấp revision có transaction và event dedup; E2E T4–T5. |
| Replay tăng count/reopen sai; status không có audit | Ledger event + update trong transaction; state/audit atomic; quyền từ server; T6–T8. |
| Cascade thiếu ngày hoặc lineage bị đổi sai | Plan expanded range, D−1 precondition, rebuild theo thứ tự; giữ lineage revision cũ; T9–T10. |
| Kill test rollback giả hoặc DB benchmark lẫn golden | Marker trước commit; stack/volume test riêng; không kill stack đang dùng cho demo/dữ liệu khác. |
| B1 báo PASS khi bỏ pending hoặc chỉ so số lượng | Manifest đối soát tập ID và attempt/event riêng; T11. |
| PR vượt 400 dòng/lịch quá tải | Nhóm PR chia theo lớp có test; bắt đầu fixture/client sớm; giới hạn UI ở Fleet/Telemetry và bảng ca lỗi, chia scaffold/Fleet/Telemetry/Error Cases thành PR riêng từ T3–T4. |
| UI lệch DTO hoặc đợi API chưa có | Chốt contract T2–T3 và response mẫu trên nhánh tích hợp; phân biệt list với envelope Telemetry; backlog API mới chuyển Tuần 5; nghiệm thu T13 với dữ liệu thật. |
| Demo correction không đổi KPI hoặc refresh giữ dữ liệu cũ | Fixture làm thay đổi kết quả nghiệp vụ; đợi job SUCCESS rồi tải lại đúng D/scope; diễn tập T14 và đối soát ảnh/API/DB trước/sau. |
| Test không chạy được vì Docker/network/runtime | Kiểm tra môi trường từ T2; lưu lỗi thực, xử lý hoặc chuyển runner có PostgreSQL; không coi code test tồn tại là test xanh. |

Tham khảo cấu hình replica: [Docker Compose services](https://docs.docker.com/reference/compose-file/services/#container_name). Cấu hình final phải được kiểm tra bằng Compose thực tế và giữ artifact.

# Kế hoạch Tuần 4 (05/10 – 09/10/2026) — B2B Reporting (J1 & J2)

> **Trọng tâm:** Idempotency, Scheduler/ShedLock, Error Case lifecycle/SLA, telemetry muộn, backfill và phục hồi sau sự cố; xem báo cáo và demo bằng Grafana.
> **Baseline cập nhật:** Commit `33142d3` của `develop`, gồm phần replay/DTO và client retry/manifest đã merge từ Thứ Hai; không bao gồm file chưa commit trong workspace.
> **Trạng thái:** Kế hoạch triển khai và tiêu chí nghiệm thu; chưa khẳng định các test, benchmark hoặc PR Tuần 4 đã hoàn thành.

**Chốt phạm vi theo Mentor (06/10):** Dùng Grafana sẵn có để xem báo cáo và demo. Bỏ toàn bộ đầu việc xây Web Portal, React/Vite, API client/proxy, build frontend và nghiệm thu UI riêng. `frontend.md` được lưu như đề xuất cũ, không phải đầu việc Tuần 4 hoặc cam kết Tuần 5.

**Căn cứ đã đối chiếu:** Mục **Tuần 4** trong `task-tracking/so-tay-j2.md` và `task-tracking/so-tay-j1.md`, cùng `chung/01`, `chung/02`, `chung/03`, `chung/06`, tại commit `7db2a22` của nhánh `feature/j2/w4-pipeline-idempotency-and-lifecycle`. Các file này có trên nhánh đó, chưa nằm trong checkout hiện tại. Có thể đọc lại bằng `git show 7db2a22:task-tracking/so-tay-j2.md` (đổi sang đường dẫn J1/chung tương ứng).

Các giá trị lease, retry, lịch làm việc và cách tổ chức triển khai bên dưới là **phương án kỹ thuật/fixture**. Không bổ sung feature ngoài sổ tay vào DoD; Grafana phục vụ trình bày kết quả theo yêu cầu Mentor.

## 1. Mục tiêu và hiện trạng

### 1.1. Kết quả cốt lõi theo sổ tay

1. Trên PostgreSQL thật, chạy cùng job **3 lần tổng cộng** trên cùng tập nguồn, ngày nghiệp vụ và cấu hình: tập khóa grain, số dòng và các giá trị nghiệp vụ không đổi; khớp ground truth.
2. Hai container cùng trigger: chỉ một execution đi vào đoạn ghi được bảo vệ; scheduler, backfill và replay không ghi chồng lên các bảng phụ thuộc.
3. Telemetry ngày D nhận tại D+1 tạo revision mới của **D**, giữ nguyên revision cũ; replay cùng event không sinh thêm revision; rollup D được tính lại và có log nguyên nhân.
4. Error case đủ 6 trạng thái; PATCH đổi trạng thái/người xử lý/ghi chú có audit; reopen giữ lịch sử `occurrence_count`. `due_at` P1/P2/P3 = 4/24/72 giờ làm việc theo config và timezone tenant. Outbox `FAILED` chỉ tạo case khi `retry_count` **vượt trần**.
5. Backfill có quyền riêng, audit, log từng job/ngày, lineage và cách tiếp tục sau lỗi. J1 có test xe xóa/tạo lại cùng ID và chuỗi `unassigned_days`.
6. Có bằng chứng kill batch giữa lúc ghi và kill ingest khi có tải; phục hồi cho kết quả đúng, B1 mất 0/trùng 0 trong DB, test đối chiếu J1–J2 xanh.
7. Nộp decision về cơ chế idempotent và chiến lược dữ liệu muộn, cùng kết quả kiểm thử dữ liệu ác ý từ review chéo.

**Cách trình bày kết quả:** Demo bằng ba dashboard Grafana hiện có: Fleet Overview, Telemetry & Battery Health, Operations Error & Action List. Số liệu khớp SQL của đúng ngày/scope; chứng minh replay, correction muộn và lifecycle bằng test, query, API vận hành và log/audit.

| Yêu cầu sổ tay | Phần triển khai/nghiệm thu trong plan |
|---|---|
| Chạy job 3 lần không đổi; chọn cơ chế và nêu lý do | Mục 1.2, T1 và decision idempotency |
| ShedLock 2 instance chỉ 1 chạy; giải thích lease | Mục 2.1–2.2, T2 |
| Backfill có quyền/audit, log từng ngày và lineage mọi dòng | Mục 2.5, T9; J1 thêm T10 |
| Kill giữa chừng và kill ingest; B1 mất 0/trùng 0 | Mục 2.2/2.6, T3/T11 và `bench/result-w4.json` |
| J2: telemetry D nhận D+1 → revision 2, giữ revision 1, rebuild/log D | Mục 2.3, T4–T5 |
| J2: lifecycle/reopen, PATCH/audit, SLA/config, Outbox vượt trần | Mục 2.4, T6–T8 |
| J1: xe xóa giữa kỳ/tạo lại, decision `is_new`, backfill chuỗi 30 ngày | Mục 2.5, T10 |
| Tài liệu và kết quả dữ liệu ác ý từ review chéo | Mục 4–5, artifact và rubric Minimum/Expected/Strong |

### 1.2. Phần đã có trên `develop` và việc còn lại

| Hạng mục | Đã có tại `33142d3` | Việc còn cần làm |
|---|---|---|
| Request hourly rollup | Upsert theo `(bucket_hour, component, route_template, error_category)`; recompute từ `ops.request_log`. | Đã có fixture replay 3 lần trên PostgreSQL; bổ sung log job và ghi `job_run_id` vào kết quả; xử lý rollback/cạnh tranh. Cột `job_run_id` đã có ở V16, SQL ghi chưa sử dụng. |
| Telemetry rollup | Upsert theo `(snapshot_date, scope_path)`; đọc `DISTINCT ON (vehicle_id) ORDER BY vehicle_id, revision DESC` trong ngày chọn. | Đã có fixture replay snapshot/rollup 3 lần; nối correction thực qua ingest, rebuild D và test đầy đủ pipeline. |
| Vehicle/Fleet/Org/User của J1 | Thay dữ liệu từng ngày bằng DELETE + INSERT trong transaction; có golden test và test chạy lại. | Mở rộng thành 3 lần; test kill/cạnh tranh, lineage, xe xóa/tạo lại và backfill chuỗi ngày. |
| Telemetry snapshot | Grain `(snapshot_date, vehicle_id, revision)`; revision lấy từ payload, cùng revision còn bị UPDATE; lọc ngày bằng `occurred_at`. | Contract ngày đo/nhận, cấp revision an toàn, giữ lịch sử bất biến và dedup replay. |
| Error case | Enum đủ 6 trạng thái; `withOccurrence()` tăng count và reopen ca đóng; schema có `due_at`, partial unique index cho fingerprint đang mở. | Luồng tiêu thụ event, dedup bền vững, API chuyển trạng thái, SLA và audit; xử lý reopen/concurrent update. Chưa có helper tên `reopen()`. |
| Scheduler/ShedLock | Chưa có dependency, lock provider, bảng lock hay scheduled trigger. Job J1 chỉ được đăng ký khi có `jobs.run.from`. | Tách đăng ký usecase khỏi one-shot runner; thêm adapter scheduler/lock, cấu hình 2 replica. |
| Backfill | `DailyJobsRunner` chạy dải ngày theo thứ tự, dừng khi lỗi. | API nội bộ có quyền, audit, kiểm tra D−1, resume và phạm vi cascade. |
| Benchmark/client | Đã có retry cùng event ID/payload, backoff/jitter, manifest/digest và aggregator đối soát tập ID; duplicate ACK được tách riêng. | Hoàn thiện drain/recovery; chạy steady-state và outage thật; lưu bằng chứng DB và kết quả B1. |
| Kiểm thử liên track | Có `FleetTelemetryReconciliationTest` chạy DB thật; `CrossReconciliationIntegrationTest` đối chiếu file ground truth. | Chạy lại sau replay/backfill/recovery; không dùng test đọc JSON để thay test kết quả thực trong DB. |
| Test/CI | Đã có unit, ArchUnit và test PostgreSQL; chưa có gate JaCoCo. | CI phải chạy test liên quan và giữ report; không bắt buộc thêm gate coverage 80% vì sổ tay không quy định. |
| Grafana | Đã có `fleet_overview.json`, `telemetry_battery_health.json`, `ops_error_action_list.json`. Query còn dùng scope `vn`, ngày mới nhất hoặc cửa sổ 24 giờ. | Kiểm tra query/đơn vị/null; chọn đúng ngày/scope demo và đối soát DB; cập nhật query ca đang mở theo lifecycle. |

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
- Bắt buộc kill container ingest khi client đang gửi, restart và đối soát mất 0/trùng 0. Ghi rõ topology để biết client còn endpoint khỏe hay thực sự gặp outage. Kịch bản tắt toàn bộ endpoint là kiểm chứng bổ sung nếu còn thời gian, không mở rộng mốc sổ tay thành yêu cầu triển khai HA.

### 2.3. Contract telemetry muộn và revision

1. Ngày nghiệp vụ D suy từ **`occurred_at` của phép đo** theo `Asia/Ho_Chi_Minh`; thời điểm tiếp nhận do server ghi `ops.ingest_event.created_at`. Không suy D từ thời điểm nhận, revision hoặc UUID event.
2. Sửa generator: bản tin correction cho D vẫn mang `occurred_at` thuộc D; test kiểm soát thời điểm gửi/clock ở D+1. Nếu có `measurement_date` trong payload thì phải khớp ngày suy từ `occurred_at`, sai trả `422`. Payload `revision` cũ chỉ là thông tin nguồn, không tự quyết định revision DB.
3. Dùng quy tắc chọn/aggregate bản tin ổn định cho một xe/ngày; tie-break có thứ tự rõ ràng. Xử lý nhiều ping khác nhau cùng xe/ngày trước khi ghi, tránh một INSERT upsert chứa nhiều dòng cùng grain. Late detection cần nhìn thời điểm nhận/checkpoint, không chỉ query lại ngày hiện tại.
4. Revision đầu là 1. Khi dữ liệu kết quả thay đổi do correction mới đã chấp nhận, cấp `max(revision)+1` dưới transaction/khóa xe-ngày; ràng buộc unique là lớp bảo vệ cuối. Revision 2 là kịch bản đầu tiên, không phải giá trị cố định cho mọi correction. Hai worker cùng correction không được tạo hai revision; correction mới không thay đổi kết quả không sinh revision vô ích.
5. Revision đã commit chỉ đọc: không UPDATE/DELETE để replay/backfill. Snapshot mới, dấu đã xử lý correction/checkpoint và lineage được commit nhất quán. Khóa chung pipeline bảo vệ các rebuild được điều phối; dedup event phải bền vững qua restart.
6. Sau khi snapshot mới commit, rebuild rollup D. Nếu bước rollup lỗi, recovery dùng lại revision đã có rồi tính rollup; không tạo revision 3 cho cùng correction. Ghi `job_run_log.metadata` gồm lý do `late_telemetry`, ngày D, revision/event tham chiếu; mở rộng port recorder hiện tại để ghi metadata, không chỉ thêm một dòng console log.
7. Test qua ingest → snapshot → rollup: D và D+1 gần ranh giới timezone, replay event, hai correction liên tiếp, nhiều ping cùng grain, hai worker, kill sau snapshot commit/trước rollup. Assert nội dung và lineage revision 1 nguyên vẹn, chỉ có revision mới cần thiết, rollup lấy bản cao nhất của đúng D.

### 2.4. Error case, quyền cập nhật và SLA

- API cập nhật theo sổ tay: `PATCH /error-cases/{id}`; GET hiện có `/reports/error-cases` giữ để đọc báo cáo. Body PATCH gồm `status`, `assignee_user_id`, `resolution_note`; actor lấy từ principal đã xác thực, không tin `actor_id` gửi từ client.
- Phạm vi Tuần 4 là **API vận hành nội bộ**. Dùng credential riêng từ env/secret cho quyền `ERROR_CASE_WRITE` và `BACKFILL`; server ánh xạ credential → principal/capability. Header chỉ là nơi mang credential, không phải bằng chứng quyền. Thiếu/sai credential trả `401`, không đủ capability trả `403`; config thiếu thì đóng quyền ghi. Không hard-code hoặc log token; credential vận hành chỉ dùng trong script/CLI có kiểm soát. SSO/RBAC khách hàng để roadmap riêng.
- Chốt transition matrix trong decision: `NEW → ACKNOWLEDGED/IN_PROGRESS/RESOLVED/WONT_FIX`; `ACKNOWLEDGED → IN_PROGRESS/RESOLVED/WONT_FIX`; `IN_PROGRESS → RESOLVED/WONT_FIX`; `REOPENED → ACKNOWLEDGED/IN_PROGRESS/RESOLVED/WONT_FIX`. `RESOLVED/WONT_FIX → REOPENED` chỉ do sự kiện mới hợp lệ. Trạng thái giống hiện tại là no-op; thay assignee/note vẫn được audit nếu giá trị thay đổi. Transition không hợp lệ trả `409`.
- Lock hàng/version khi cập nhật. Status, assignee/note và audit commit cùng transaction ở adapter; lỗi audit phải rollback status. Retry command có request ID ổn định không tạo audit trùng. Audit lưu actor, before/after, thời điểm, trace/request ID; nguồn business metadata được kiểm tra và che PII.
- Bổ sung consumer cho `ops.error`: hiện `ErrorCaseDetector` chưa được gọi từ luồng ingest thực. Dấu đã xử lý `event_id` và cập nhật count/case nằm trong cùng transaction. Fingerprint dùng để gộp nguyên nhân, không thay thế dedup event. Replay không tăng count; sự kiện mới cùng fingerprint của ca đóng mới reopen, giữ count và lịch sử trước đó. Repository phải tìm được ca đóng cần reopen và bảo đảm không có hai ca mở cùng fingerprint.
- Outbox theo sổ tay: trạng thái `FAILED` **chỉ tạo case khi `retry_count > retry_limit`**; trần lấy từ config. Test tại `limit−1`, `limit` đều chưa tạo case; `limit+1` tạo đúng một case, replay không tăng count. Chốt nghĩa của bộ đếm với adapter nguồn trong decision; không tự đổi sang `>=`. Retry thành công không tạo case; không áp dụng bộ lọc Outbox lên mọi `ops.error` source.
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
- Sửa aggregator đối chiếu **tập ID**, không chỉ số dòng. Với tập DB **B** thuộc run: `lost = |E − B|`, `unexpected = |B − E|`, `duplicate_rows = row_count − distinct_id_count`. PASS khi cả ba bằng 0 và không còn event chưa xác nhận sau đối soát DB. ACK bị mất nhưng DB có đúng ID được xác nhận đã giao; phân biệt với event thật sự còn thiếu. Chỉ dùng throughput làm kết quả B1 hợp lệ khi mất 0/trùng 0 theo `chung/06`. Duplicate response không làm tăng `duplicate_rows`. Kiểm tra thêm ACK sau commit trong kịch bản response bị mất.
- Tách `steady_state` và `outage` trong `bench/result-w4.json`; lưu commit, máy, số client/replica, event mix, phát tin/drain time, thời điểm kill/restart, recovery time, throughput và p95. Phân biệt latency từng attempt với latency giao event từ lần đầu đến ACK; không dùng p95 steady-state thay p95 outage.
- So sánh Tuần 2 chỉ khi cùng máy/tải/cấu hình; nếu khác, ghi giới hạn so sánh. Không cam kết p95 giảm khi chưa có thay đổi và phép đo chứng minh.
- Stack benchmark tách khỏi golden dataset vì sự kiện bench có thể làm lệch snapshot/rollup. Lưu lệnh chạy, manifest/digest và kết quả đối soát để tái lập.

### 2.7. Grafana phục vụ kiểm chứng và demo

- Dùng ba dashboard đã provision trong `grafana/provisioning/dashboards/`: `fleet_overview.json`, `telemetry_battery_health.json`, `ops_error_action_list.json`. J1 kiểm tra Fleet; J2 kiểm tra Telemetry, request metrics và Action List. Chỉ sửa query/panel cần thiết để phản ánh đúng nghiệp vụ.
- Fleet và Telemetry phải đọc cùng ngày D/scope demo. Query hiện dùng ngày mới nhất và scope `vn`; bổ sung biến ngày/scope hoặc query cố định cho fixture demo, ghi rõ lựa chọn trong hướng dẫn. Không lấy dashboard ngày mới nhất làm bằng chứng correction của ngày lịch sử khác.
- Request metrics chọn đúng khoảng giờ chứa fixture/spike 02:00 theo `Asia/Ho_Chi_Minh`; không dùng cửa sổ `now() - 24h` để đối chiếu dữ liệu seed lịch sử. Không cộng nhiều grain rồi coi đó là percentile chung.
- Grafana đọc tỷ lệ `reporting_rate` trong DB theo đơn vị 0–1; cấu hình phần trăm tương ứng. Không nhầm với DTO `reporting_rate_pct` 0–100. Giữ `null` khi mẫu số bằng 0/SoH thiếu; không biến thiếu dữ liệu thành KPI 0.
- Action List hiển thị trạng thái, severity, occurrence count và thời điểm; bổ sung assignee/due_at nếu cần kiểm chứng SLA. Ca đang mở là `NEW`, `ACKNOWLEDGED`, `IN_PROGRESS`, `REOPENED`; cả `RESOLVED` và `WONT_FIX` đều là ca đóng. Query hiện chỉ loại `RESOLVED` cần được sửa khi nghiệm thu lifecycle.
- Cập nhật trạng thái và backfill bằng API/script vận hành được xác thực; lưu request, audit và run ID. Grafana đọc kết quả sau transaction, không cần nút ghi dữ liệu trên dashboard.
- Diễn tập correction: lưu SQL/số liệu Grafana của D → gửi correction đo ở D nhưng nhận tại D+1 → chờ rebuild D `SUCCESS` → refresh dashboard cùng ngày/scope. Đối chiếu KPI trước/sau và query revision/lineage; replay correction phải giữ nguyên kết quả. Lưu fixture, lệnh reset, event/run ID và ảnh dashboard.

## 3. Phân công và kế hoạch PR

J1 chịu trách nhiệm Vehicle/Fleet/Org/User, cascade J1, decision xe xóa/tạo lại và đối soát dashboard Fleet. J2 chịu trách nhiệm scheduler/lock adapter chung, Telemetry, Error Case, B1 client/aggregator, API vận hành và đối soát dashboard Telemetry/Action List. Hai track review chéo contract/migration, kết quả DB và Grafana; J1 duyệt phần J2 trước Mentor theo quy định.

Mỗi mục dưới đây là **nhóm PR nhỏ**, không phải cam kết gói toàn bộ tính năng trong một PR. Mỗi PR phải có kiểm chứng phù hợp và build được; không đưa endpoint ghi vào sử dụng trước khi quyền/audit sẵn sàng.

| Nhóm | Phạm vi và điểm nghiệm thu | Phụ thuộc |
|---|---|---|
| A — Baseline/test | Chuẩn hóa contract/decision; mở rộng replay DB 3 lần; kiểm tra CI chạy unit/ArchUnit và test DB cần thiết. | Snapshot `develop` |
| B — Scheduler/lock | Dependency/provider/migration; adapter điều phối; Compose/test hai replica chia PR riêng. | A; thống nhất tên khóa J1–J2 |
| C — Error lifecycle | Transition/SLA config; event ledger/consumer; transaction/audit; quyền/API và integration test chia PR theo lớp. | A; contract event và calendar |
| D — Telemetry muộn | Contract/generator fixture; snapshot immutable và cấp revision; trigger rebuild/metadata; E2E recovery. | A, B; phối hợp schema J1 |
| E — Backfill | Ports/plan cascade; persistence/audit/idempotency key; service; API có quyền; test resume/lineage. | B; C/D tương ứng pipeline gọi |
| F — B1/recovery | Client retry/manifest; aggregator; script kill batch/ingest và artifact. | B, D, E; bắt đầu client từ Thứ Hai |
| G — Grafana và demo | Kiểm tra/sửa query ngày/scope, request window, tỷ lệ/null và ca đang mở; hướng dẫn demo, ảnh và SQL đối soát T13–T14. | Dashboard hiện có; kết quả DB từ C/D/E/F; mục 2.7 |

- Mỗi PR additions + deletions ≤ 400 dòng, tính cả test/config/docs. Không tự miễn lockfile/fixture; nếu có nhu cầu ngoại lệ phải chốt với Mentor trước PR đó. Artifact lớn không gộp vào PR logic; dùng fixture nhỏ có seed ổn định.
- Đo bằng `git diff --numstat develop...HEAD` hoặc merge-base tương ứng của stacked PR; không dùng biểu thức giả `git diff --stat ... <= 400`. Ghi tổng vào mô tả PR. Nếu quá giới hạn, chia tiếp theo contract, adapter/usecase và tích hợp có test.
- Commit `w4: <mô tả>`, dòng đầu ≤ 72 ký tự. Mô tả đủ **Làm gì / Vì sao / Test thế nào / Còn chưa chắc chỗ nào / Notes (đã hỏi AI những gì)**. Code qua feature branch và PR; không push thẳng `develop/main`.
- Migration mới phải phối hợp số với J1 và kiểm tra số đã dùng trên nhánh tích hợp; không tự ấn định số từ plan cũ. Không sửa migration đã merge. Chỉ thêm migration cho phần thiếu thực sự; giữ nguyên grain đã chốt.

## 4. Lịch thực hiện và điều kiện chuyển bước

Lịch triển khai dưới đây là mục tiêu, không phải bằng chứng hoàn thành. Theo `chung/01`: T3/T5 làm việc riêng với Mentor 30 phút, T4 review chéo 60 phút; T6 sáng demo 10 phút và kiểm tra 90 phút, chiều nhận điểm/chữa bài/chốt tuần sau 45 phút. Giờ cụ thể theo nhóm; không bổ sung đầu việc luyện offline vào plan này.

```mermaid
gantt
    title Tuần 4: backend chịu lỗi và demo Grafana
    dateFormat YYYY-MM-DD
    section 05/10
    Contract và replay PostgreSQL 3 lần :2026-10-05, 1d
    Client retry manifest và aggregator :2026-10-05, 1d
    section 06/10
    Scheduler lock và hai replica      :2026-10-06, 1d
    Lifecycle SLA audit và quyền        :2026-10-06, 1d
    Kill-smoke và kiểm tra CI           :2026-10-06, 1d
    section 07/10
    Revision muộn và backfill resume    :2026-10-07, 1d
    Review chéo và đối chiếu DB         :2026-10-07, 1d
    Rehearsal B1 có outage              :2026-10-07, 1d
    section 08/10
    Kill recovery và B1 artifacts       :crit, 2026-10-08, 1d
    Test liên track và dữ liệu ác ý    :2026-10-08, 1d
    Đối soát và diễn tập Grafana        :2026-10-08, 1d
    section 09/10
    Nghiệm thu backend và demo Grafana  :crit, 2026-10-09, 1d
```

| Ngày | J1 | J2 | Điều kiện nghiệm thu trong ngày |
|---|---|---|---|
| **T2 05/10** | Replay Vehicle/Fleet/Org/User 3 lần; xác định cascade/xe xóa-tạo lại; thống nhất ngày/scope fixture. | Replay request/telemetry DB; chốt ngày đo/revision, error event và quyền API; bắt đầu retry/manifest/aggregator. | Contract/fixtures nhất quán; biết gap thực tế; lưu kết quả test nghiệp vụ DB. Code đã merge cần gắn bằng chứng CI/test, không coi merge là đủ nghiệm thu. |
| **T3 06/10** | Nối job usecase vào điều phối có khóa; test job/ngày phụ thuộc; phối hợp số migration. | Scheduler/provider/Compose hai replica; lifecycle/SLA/audit và quyền ghi; kill-smoke sớm; kiểm tra CI chạy test đúng phạm vi. | Có test tranh khóa thật giữa hai replica; test lifecycle/SLA/quyền và audit rollback; stack test tách riêng, đã thử kill/restart. |
| **T4 07/10** | Backfill chuỗi ngày, lineage, xe xóa/tạo lại; review contract và kết quả J2. | Correction D+1 → revision mới của D qua ingest; backfill có audit/resume; rehearsal B1 có outage; chuẩn bị fixture làm đổi KPI. | Review chéo 60 phút; revision cũ bất biến, replay không tạo revision thừa; DB reconciliation sau backfill; có kết quả outage thử và danh sách lỗi cần sửa. |
| **T5 08/10 sáng** | Cùng J2 kiểm tra rollback, cascade sau recovery và artifacts. | Chốt kill batch/ingest; drain/recovery B1 và đối soát manifest với DB; sửa lỗi race/recovery còn lại. | Các test cốt lõi T1–T4 và T6–T12 đạt bằng run thực; T5 bổ sung sau đó; thất bại còn lại được ghi rõ; `bench/result-w4.json`, log/run ID và report test có thể tái lập. |
| **T5 08/10 chiều** | Đối chiếu Fleet đúng ngày/scope với SQL; bổ sung dữ liệu review chéo và kiểm chứng J1. | Đối chiếu Telemetry/request/Action List trên Grafana; sửa query cần thiết; diễn tập correction, lifecycle và backfill; chốt report test/CI, kết quả dữ liệu ác ý, decision và README demo. | T13–T14 có SQL và ảnh Grafana trước/sau; CI/test xanh; lệnh demo/reset đã chạy được, không phụ thuộc build frontend. |
| **T6 09/10** | Cùng J2 nghiệm thu số liệu, trình decision và demo chung; thi/vấn đáp theo lịch Mentor. | Chỉ sửa lỗi chặn nghiệm thu; demo replay/lock/revision/lifecycle/backfill/recovery bằng API, DB, log và Grafana; chốt việc tồn đọng. | Trình bằng chứng thật cho từng DoD, kết quả B1 và CI; demo 10 phút đã diễn tập; báo cáo phần chưa đạt và kế hoạch xử lý. |

**Nếu trễ:** Dùng toàn bộ thời gian đã bỏ UI để hoàn tất backend, kiểm thử PostgreSQL, recovery và artifact. Giữ dashboard hiện có, chỉ chỉnh query cần thiết cho kết quả đúng; chart mới/tối ưu thêm là tùy chọn sau nhiệm vụ cốt lõi. Ghi rõ DoD chưa đạt, không giảm test hoặc dùng ảnh dashboard thay bằng chứng DB.

## 5. Definition of Done và bằng chứng nộp

T1–T4 và T6–T12 kiểm chứng yêu cầu cốt lõi và các ranh giới dễ sai. T5 là test bổ sung cho race/recovery sau khi kịch bản D+1 → revision 2 và kill/replay cốt lõi đạt. T13–T14 là checklist trình bày/đối soát trên Grafana. Correction tiếp theo/revision 3 là mở rộng kiểm thử, không thêm tính năng phải demo trong tuần này. Tên test bổ sung không khẳng định file/test đã tồn tại trên baseline.

| ID | Kịch bản kiểm chứng | Assert và bằng chứng |
|---|---|---|
| T1 | PostgreSQL replay 3 lần trên mọi job liên quan | Cùng grain/count/metric nghiệp vụ; metadata được loại khỏi phép so sánh có chủ đích; raw nguồn giữ nguyên. |
| T2 | Hai container trigger cùng lúc; scheduler tranh với backfill | Chỉ một writer trong critical section; replica còn lại skip/409 theo loại trigger; ảnh/log lock owner và số execution. |
| T3 | Kill batch ở ~40% chưa commit rồi resume | Step đang ghi rollback; step đã commit giữ lại; run bỏ dở được đối soát; kết quả cuối khớp golden và reconciliation. |
| T4 | Telemetry D nhận tại D+1 và replay correction | Revision 1 và lineage giữ nguyên; tạo revision 2 đúng D, replay không sinh revision thừa; rollup đọc revision cao nhất và có log lý do. |
| T5 (bổ sung) | Hai worker/sự kiện cùng grain; kill giữa snapshot và rollup | Không duplicate revision/overwrite lịch sử; recovery không sinh revision vô ích; không writer cũ commit đè kết quả mới. |
| T6 | Error consumer replay, event mới, reopen và Outbox boundary | Count chính xác, lịch sử giữ lại, một case mở/fingerprint, `FAILED` và `retry_count > retry_limit` mới tạo case; bằng trần chưa tạo. |
| T7 | PATCH state/assignee/note, concurrent update, audit lỗi | Transition matrix đúng; no-op không tạo audit rác; actor từ principal; audit lỗi rollback state; 401/403/409 có test. |
| T8 | SLA config/tenant calendar | P1/P2/P3, giờ nghỉ/cuối tuần/timezone, reopen cycle; không kéo dài due_at do replay. |
| T9 | Backfill range chồng nhau, thiếu D−1, lỗi giữa dải, retry command | Quyền/audit/idempotency key đúng; cascade đủ; lineage job step đúng; resume ra cùng kết quả chạy sạch. |
| T10 | J1 xe xóa/tạo lại cùng ID và backfill 30 ngày | Decision `is_new`; `removed_1d`, D−7 và chuỗi `unassigned_days` đúng ở mọi scope/ngày bị ảnh hưởng. |
| T11 | B1 steady-state và ingest outage có retry | Manifest E so với DB B; lost/unexpected/duplicate_rows/pending cuối = 0; recovery time và latency định nghĩa rõ. |
| T12 | Liên track sau replay/backfill/recovery | `FleetTelemetryReconciliationTest` và golden có DB thật xanh; đủ scope/ngày, không chỉ so file JSON hoặc hai bảng rỗng. |
| T13 | Grafana Fleet/Telemetry/Operations đúng dữ liệu demo | Ba dashboard provision và đọc DB thật; Fleet/Telemetry cùng ngày/scope; request đúng khoảng giờ/timezone; tỷ lệ/null đúng; Action List loại cả hai trạng thái đóng. Lưu query đối soát, lệnh chạy và ảnh dashboard. |
| T14 | Demo correction/lifecycle/backfill qua API, DB và Grafana | Correction của D nhận tại D+1 → rebuild D thành công → refresh dashboard đúng D/scope; KPI trước/sau khớp SQL và revision cũ bất biến theo T4–T5. PATCH lifecycle có audit/SLA; backfill có run log và kết quả đối soát. Lưu script, event/run ID, ảnh Grafana và query/test; không thay integration test bằng ảnh. |

- **Test/CI:** Giữ unit test usecase không cần DB, ArchUnit và integration test PostgreSQL thật; báo cáo test gắn với commit/run nghiệm thu. Sổ tay không yêu cầu ngưỡng JaCoCo 80%, nên không đưa gate đó vào DoD Tuần 4. Có thể thêm coverage report sau khi nhiệm vụ cốt lõi đạt nếu còn thời gian.
- **Artifact:** `bench/result-w4.json`; decision về lock/runtime, telemetry revision, lifecycle/calendar và xe xóa/tạo lại; hướng dẫn chạy test/Compose riêng; report test/CI; kết quả chịu dữ liệu ác ý từ review chéo; audit/log/run ID phục hồi; README demo bằng Grafana/API/SQL, fixture/script correction, query đối soát và ảnh dashboard trước/sau T13–T14. File kết quả chỉ được sinh từ run thực, chưa đo thì ghi chưa có kết quả.
- **Rubric sổ tay:** Minimum = chạy lại không crash và có `job_run_log`; Expected = idempotency có test, ShedLock, backfill, lineage đầy đủ và revision J2/xe xóa giữa kỳ J1 đúng. Strong = chịu được **≥80% dữ liệu ác ý**, chỉ rõ điều kiện pipeline vẫn sai và có test/alert cho giới hạn đó, so sánh versioned với upsert bằng số trên cùng workload. Kết quả review chéo vẫn phải nộp dù chưa đạt Strong; ghi tổng ca, số pass/fail và nguyên nhân. `chung/06` thêm mức Strong B1: nhanh hơn Tuần 2 mà vẫn mất 0/trùng 0. Không thay 80% dữ liệu ác ý bằng 80% coverage.
- **Demo 10 phút:** Chuẩn bị image/dependency, DB test, seed, revision ban đầu và fixture trước. (1) 2 phút trình replay 3 lần và test DB; (2) 2 phút trình hai replica tranh khóa và bằng chứng kill/rollback/recovery; (3) 2 phút gửi correction, rebuild D, refresh Grafana và query revision cũ; (4) 2 phút PATCH lifecycle/SLA/audit và backfill/log/cascade; (5) 2 phút trình B1, reconciliation và CI/test. Lệnh thao tác dùng API/script đã kiểm chứng. Benchmark 60 giây, backfill 30 ngày và kill test dài trình artifact từ run thật kèm lệnh tái lập; không chạy hết trong cửa sổ demo. Thời gian thi/vấn đáp theo xác nhận Mentor.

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
| PR vượt 400 dòng/lịch quá tải | Chia PR theo lớp có test; bắt đầu fixture/client sớm; ưu tiên backend/DoD và chỉ sửa query Grafana cần thiết. |
| Dashboard đọc sai ngày/scope, đơn vị hoặc trạng thái đóng | Đối chiếu raw SQL với panel; chọn đúng D/scope, khoảng request và timezone; kiểm tra reporting rate 0–1, null và cả `RESOLVED/WONT_FIX`; T13. |
| Demo correction không đổi KPI hoặc panel vẫn đọc ngày khác | Fixture làm thay đổi kết quả nghiệp vụ; đợi job SUCCESS rồi refresh Grafana đúng D/scope; diễn tập T14 và đối soát ảnh/SQL/revision trước/sau. |
| Test không chạy được vì Docker/network/runtime | Kiểm tra môi trường từ T2; lưu lỗi thực, xử lý hoặc chuyển runner có PostgreSQL; không coi code test tồn tại là test xanh. |

Tham khảo cấu hình replica: [Docker Compose services](https://docs.docker.com/reference/compose-file/services/#container_name). Cấu hình final phải được kiểm tra bằng Compose thực tế và giữ artifact.

# Kế hoạch Tuần 5 (12/10 – 16/10/2026) — J2 và phối hợp J1

> **Mục tiêu:** Đạt mức Expected: API có phân quyền được kiểm thử; cache ít nhất hai endpoint; benchmark khi ingest còn chạy; ít nhất bốn rule có runbook, recall ≥60%; xuất Parquet được.
> **Baseline:** `develop a1b2af6`. Đây là kế hoạch triển khai và nghiệm thu, không phải xác nhận tính năng đã hoàn thành hoặc kết quả đã đo.
> **Trình bày:** Dùng Grafana, API/script, SQL và artifact; không xây frontend riêng.

## 1. Phạm vi và hiện trạng

J2 phụ trách Request Report, Action List/Error Case và Telemetry. Plan này chỉ cam kết công việc J2; mục phối hợp ghi việc cần thống nhất với J1, không giao task hoặc xác nhận nghiệm thu thay J1.

| Hạng mục | Hiện trạng trên baseline | Việc J2 cần làm |
|---|---|---|
| Pipeline tuần 4 | Scheduler/ShedLock, khóa `report-write-pipeline`, replay/backfill, audit, lineage, telemetry revision và lifecycle đã có | Giữ contract/grain, chạy regression khi thay đổi phần liên quan |
| API đọc J2 | `/reports/error-cases` lọc component; `/reports/telemetry-overview` lọc ngày/scope; chưa có bộ API tuần 5 với auth, cursor và metadata thống nhất | Bổ sung API, scope tại SQL, timeout, cursor, whitelist và export |
| API ghi J2 | `PATCH /error-cases/{id}` dùng credential vận hành; transaction trạng thái/audit và idempotency đã có | Adapter Action List tái sử dụng nghiệp vụ, bổ sung quyền ghi và kiểm tra scope của case |
| Access/report dùng chung | J1 đã merge bearer-token caller, đọc grants DB, scope policy, cursor, response metadata và query timeout | Kiểm tra khả năng dùng chung; mở rộng cho route J2, không sao chép hoặc đổi contract J1 tùy tiện |
| Alert dùng chung | J1 đã có evaluator/store, dedup, cooldown, recovery, freshness, runbook và V22 | Thêm rule nghiệp vụ J2, fixture và số đo riêng; không tính rule J1 thay cho bốn rule J2 |
| Cache/Parquet/benchmark tuần 5 | Chưa thấy triển khai hoặc kết quả trong baseline | Redis, invalidation, materialized view, CSV/Parquet, dictionary và `bench/result-w5.json` |

Các việc nhỏ tuần 4 theo dõi song song: khôi phục assert replay ba lần của bốn golden test J1 bị mất khi tích hợp; phối hợp trả Fleet dashboard về `editable: false`; xác nhận bằng chứng cascade 30 ngày của J1 và nộp kết quả review chéo. Không sửa các test J1 ngoài task khôi phục riêng có diff rõ ràng.

Mức Expected không yêu cầu precision ≥70%, recall ≥80%, chịu ≥80% dữ liệu ác ý, so sánh versioned/upsert bằng số hoặc DuckDB. Vẫn nộp kết quả review chéo; vẫn giữ các đầu việc API, CSV, materialized view, benchmark A/B/C và test dữ liệu bình thường. Bẫy batch 02:00 được đưa vào fixture và báo cáo giới hạn; chứng minh loại hoàn toàn bằng số là mục tiêu mở rộng, không thay recall ≥60%.

## 2. Contract API và phân quyền

### 2.1. Các endpoint dự kiến

| API | Dữ liệu và hành vi chính |
|---|---|
| `GET /reports/requests/hourly` | Rollup giờ trong khoảng có giới hạn, scope, component/route; count và p50/p95/p99 đúng từ dữ liệu thô |
| `GET /requests/top-errors` | Top lỗi trong khoảng/scope, thứ tự ổn định, giới hạn số dòng; định nghĩa denominator/error category trước khi viết SQL |
| `GET /action-list` | Filter status/severity/assignee/component, scope, cursor và sort whitelist; mặc định ca mở, có cách đọc ca đóng |
| `PATCH /action-list/{id}` | Status/assignee/note, quyền ghi và scope; giữ transition, audit, actor từ principal và command idempotency hiện có |
| `GET /action-list/export.csv` | Cùng filter, quyền và tập dữ liệu như danh sách; giới hạn export và thứ tự ổn định |
| `GET /telemetry/daily` | Ngày/scope, rollup của revision hiện hành, giữ NULL và đơn vị 0–1/0–100 rõ ràng |
| `GET /telemetry/vehicles?data_status=MISSING` | Danh sách xe thiếu dữ liệu đúng ngày/scope; lấy tập xe từ vehicle snapshot, LEFT JOIN telemetry revision cao nhất |

Chốt đường dẫn PATCH theo resource ID, tên tham số, schema body và chính sách tương thích hai API đọc cũ trước PR adapter. API cũ nếu giữ phải được bảo vệ cùng policy khi trả cùng dữ liệu; không để đường dẫn thay thế bỏ qua auth. Không đổi API vận hành tuần 4 bằng alias thiếu quyền/audit.

### 2.2. Identity, scope và validation

- Dùng principal xác thực phía server và grants còn hiệu lực; không tin user ID, actor hoặc scope mode trong request. Credential rỗng/sai → `401`; thiếu quyền đọc/ghi hoặc scope vượt grants → `403`.
- `SELF_ONLY`: so sánh `=`; `SELF_AND_CHILDREN`: `<@`; `GLOBAL`: không có ràng buộc scope từ grant. Scope request là filter thu hẹp, GLOBAL không bị mặc định khóa vào `vn`. Chốt biểu diễn request không có scope và kiểm thử nhiều root tenant.
- Đẩy filter quyền vào SQL trước aggregate/pagination/export. Không lấy toàn bộ rồi lọc trong Java; không trả rollup tổ tiên chứa dữ liệu ngoài grant của caller SELF_ONLY.
- Quyền ghi Action List là capability riêng cộng scope của case; read token không tự thành write token. `BACKFILL_TOKEN` và `ERROR_CASE_WRITE_TOKEN` tiếp tục chỉ phục vụ API vận hành tương ứng; không đưa token vào Grafana hoặc cache/log.
- PATCH dùng case thật trong DB để kiểm tra tenant; thao tác kiểm tra scope và ghi phải tránh race. Giữ status và audit atomic, no-op/idempotency đúng, invalid transition → `409`.
- Sort lấy từ enum/whitelist SQL cố định, có khóa ID làm tie-break; không nội suy tên cột client. Cursor chứa sort/value/ID và context filter, không dùng lại sang scope/filter khác để mở quyền.
- Page size, top limit, dải ngày và export có cap cấu hình; cursor/date/filter/sort không hợp lệ → `422`; query timeout → `503`. Dải report tối đa 365 ngày, cap nhỏ hơn cho query raw nặng được ghi rõ trong contract.
- Mỗi response JSON có `{data, meta}` và `meta.data_as_of`; list có `next_cursor`. Phân biệt thời điểm dữ liệu với thời điểm trả response; chưa build thì metadata thể hiện thiếu dữ liệu, không giả thành dữ liệu mới.

### 2.3. Grain, percentile và độ tươi

- `rpt.request_hourly_rollup` hiện có grain giờ/component/route/error category, không có tenant scope. Không dùng số toàn hệ thống để trả report tenant: query scoped phải tính từ `ops.request_log` đã lọc quyền, hoặc projection mới được review; giữ nguyên grain bảng hiện có.
- Tính percentile từ duration thô trong đúng nhóm; không lấy trung bình/cộng percentile giữa giờ, route hay scope. Phân biệt HTTP error, timeout và outcome; fixture gồm spike 02:00, mẫu nhỏ và khoảng rỗng.
- Telemetry dùng ngày đo theo +07, revision cao nhất của đúng xe/ngày; không gán MISSING chỉ vì NULL của một chỉ số. Chốt mapping `data_status` theo enum/schema hiện tại, phân biệt với bảy trạng thái odometer; chốt denominator và trường hợp xe không có bản tin.
- Với report đọc `rpt.*`, lấy freshness từ dữ liệu/run thực sự được đọc. Với raw request/case hiện tại, định nghĩa watermark hoặc thời điểm đọc snapshot nguồn rõ ràng; không dùng SUCCESS của job không liên quan. Metadata và dữ liệu phải cùng snapshot đọc hoặc có kiểm chứng race khi rebuild.
- Chốt semantics `data_as_of`, `generated_at`, `revision` với J1. Revision số lần build thành công của API J1 không đồng nghĩa telemetry revision; không dùng thay thế nhau khi invalidation hoặc tính dữ liệu mới nhất.

## 3. Cache Redis và materialized view

- Cache ít nhất `/telemetry/daily` và `/reports/requests/hourly`, sau khi API có test auth/scope và SQL đúng. Auth chạy trước cache lookup; cache key có policy/grants, requested scope, range/ngày, filter, sort/cursor và version/watermark dữ liệu.
- Không cache `401/403/422/503`. Không để cùng key trả dữ liệu của caller có quyền rộng hơn. Hết hiệu lực grants phải có hiệu lực ngay qua auth/policy key, không chờ TTL.
- Invalidate sau commit thành công của job/rebuild/backfill; raw request report cần invalidation khi raw ingest/request log đổi. Action List nếu cache về sau phải invalidate sau occurrence/reopen/PATCH. Không invalidate từ transaction bị rollback.
- Job cập nhật DB không phụ thuộc Redis để commit. Dùng event/version bền vững để tránh missed invalidation giữa commit và publish; TTL là giới hạn dự phòng được đo, không thay yêu cầu invalidation theo event.
- Redis timeout/mất kết nối → đọc DB và trả `200` khi DB khỏe, với timeout cache ngắn; phục hồi không phục vụ cache cũ sai revision. Test outage/recovery trên stack riêng và đo cả p95 fallback.
- Thêm một materialized view cho query đọc nhiều đã chọn bằng EXPLAIN/benchmark. Chốt projection trước migration, giữ cùng grain/filter/NULL/percentile như query gốc; kiểm tra index unique nếu dùng refresh concurrently.
- Refresh sau commit nguồn, có log/version và chính sách fallback query gốc khi projection chưa refresh. Không báo dữ liệu mới khi view còn cũ; không sửa migration đã merge hoặc mặc định dùng số V23 khi chưa phối hợp J1.

## 4. Alert J2 và đo chất lượng

| Rule dự kiến | Signal và ranh giới cần chốt | Runbook cần có |
|---|---|---|
| Request error rate cao | Scope/component/route, min_sample, denominator gồm timeout theo contract; cửa sổ giờ | Kiểm tra raw/request outcome, nguồn lỗi, quyền truy cập và hướng xử lý |
| Request p95 cao | Duration thô, đủ mẫu, consecutive và cửa sổ; có batch 02:00 | Phân biệt batch/traffic bất thường, query/tracing và cách xác nhận hồi phục |
| Error Case P1 quá hạn chưa xử lý | Ca mở, `due_at`, assignee và lịch tenant; ca đóng không bắn | Xác nhận SLA/audit, phân công và thao tác lifecycle hợp lệ |
| Telemetry thiếu dữ liệu bất thường | Tỷ lệ MISSING theo scope/ngày, đủ mẫu; đúng tập xe/denominator | Kiểm tra ingest muộn, revision/rebuild và đối chiếu Fleet |

- Đây là bốn rule đề xuất J2, tên/ngưỡng chốt bằng fixture nhỏ có nhãn trước khi viết persistence. Tái sử dụng evaluator/store J1 khi phù hợp; không đổi policy hoặc rule ID J1 trong task J2.
- Mỗi rule có runbook, dedup theo rule/scope/resource/window phù hợp, min_sample/consecutive khi cần, cooldown và tự đóng khi hồi phục. Trạng thái phải bền vững qua restart và không bắn trùng giữa hai replica.
- Chốt cách đánh giá correction/backfill: observation trùng không bắn lại, dữ liệu cùng ngày được sửa không bị bỏ qua vĩnh viễn vì timestamp đã đánh giá. Kiểm tra giới hạn checkpoint hiện tại trước khi dùng chung.
- Fixture có sự cố được gắn nhãn trước, dữ liệu bình thường, mẫu nhỏ, batch 02:00, correction và recovery. Test bình thường không có alert là bắt buộc; ghi rõ case batch được nhận diện hay còn false positive.
- Đo TP/FP/FN, precision, recall và MTTD từ replay dùng code production. Chốt đếm incident/alert và đơn vị MTTD; báo tổng và từng rule, không loại ca khó sau khi đo để nâng recall.
- Expected: ít nhất bốn rule có runbook, recall tổng ≥60%, có số đo và test no-alert/dedup/cooldown/recovery. Không đặt gate precision ≥70% hoặc recall ≥80%; absence rule nâng cao và DuckDB để ngoài scope cam kết.

## 5. CSV, Parquet, dictionary và benchmark

### 5.1. Export

- CSV Action List dùng cùng authorization/filter SQL với API list, không chỉ xuất page đầu. Cap số dòng/time, escaping CSV và chặn formula injection cho ô văn bản; không xuất token hoặc metadata nhạy cảm không thuộc contract.
- Parquet là lệnh/script backend có phạm vi ngày/scope và authorization rõ ràng. Nếu thêm HTTP download phải áp cùng quyền, cap và timeout; không tạo endpoint export công khai.
- Dataset tối thiểu đề xuất: telemetry snapshot revision hiện hành và rollup theo ngày/scope. Chốt danh sách cột/types trước PR; mode lịch sử revision nếu có phải tách rõ, giữ lineage.
- Data dictionary gồm grain, nguồn cột, kiểu, timezone, unit, enum, NULL, revision và lineage. Test đọc lại Parquet bằng reader độc lập, đối soát count/grain/value với SQL trên DB thật; file xuất lớn để artifact ngoài Git.
- CSV/Parquet kèm header hoặc manifest ghi ngày/scope, filter, watermark và số dòng để đối soát; không đặt JSON envelope vào nội dung file export.

### 5.2. Benchmark A/B/C khi ingest còn chạy

| Cấu hình | Đường đọc | So sánh |
|---|---|---|
| A | Query gốc, tắt Redis | Baseline correctness và latency |
| B | Query gốc với Redis | Cold/warm cache, invalidation và fallback khi Redis lỗi |
| C | Materialized view đã refresh, tắt Redis | Hiệu quả projection, chi phí refresh và độ trễ dữ liệu |

- Chọn ít nhất một endpoint có cùng semantics cho cả A/B/C; nếu projection khác API cache đã chọn thì thêm benchmark phù hợp, không so hai query trả kết quả khác nhau.
- Giữ máy, dataset, seed, scope, ngày, client concurrency, request mix và cửa sổ đo giống nhau; ghi phiên bản code/config. Có warmup, pha đo cố định, client ingest liên tục và drain/reconciliation riêng.
- Ghi p50/p95/p99 API, throughput, error/timeout, sample count, cache hit/miss, latency ingest và lost/duplicate/pending. Phân biệt latency attempt với event delivery; kết quả API phải khớp SQL ở watermark đã ghi.
- `bench/result-w5.json` chỉ sinh từ run thật, kèm lệnh tái lập và artifact manifest/DB IDs. Không dùng số B1 tuần 4 làm kết quả API tuần 5 hoặc cam kết nhanh hơn trước khi đo.
- Dùng stack/project/network/volume riêng cho Redis outage, load và refresh test. Không kill/reset DB demo/UAT hoặc ngắt WARP; không tự deploy UAT. Benchmark/Parquet không trộn dataset với golden/demo đang dùng.

## 6. Phối hợp J1 và các quyết định cần xác nhận

| Chủ đề | Baseline/đề xuất phối hợp | Điều kiện trước PR liên quan |
|---|---|---|
| Auth và scope | Dùng chung access context, mở bảo vệ route J2; GLOBAL không scope request cần contract rõ | J1 review policy/alias/multiple roots; không mở rộng quyền ngầm |
| Response và cursor | Dùng shared response, timeout và cursor khi đáp ứng query J2 | Chốt watermark/revision, sort/tie-break, context filter và error envelope |
| Event/cache | Job/rebuild/backfill và ingest đều có thể làm dữ liệu thay đổi | Chốt event/version sau commit, vùng invalidation và cách retry bền vững |
| Alert | Dùng chung store/evaluator có thể giảm trùng lặp | Chốt rule IDs, scheduler, checkpoint khi correction và quyền xem signal |
| Migration | V22 hiện dùng cho alert J1 | J1 xác nhận số mới trước khi tạo migration MV/cache ledger nếu cần |
| Nghiệm thu J1 | API/alert đã merge không đồng nghĩa đủ Expected tuần 5 | J1 xác nhận cache ≥2 API, MV, Parquet, A/B/C và benchmark khi ingest; J2 không nhận làm thay |
| Grafana/demo | Giữ datasource UID, provisioning và read-only configuration đã chốt | Cùng ngày/scope/watermark, không đưa credential vào dashboard; Fleet JSON giữ `editable: false` |

Nếu chưa xác nhận một phần dùng chung, vẫn làm domain/fixture/port J2 độc lập. Thay đổi adapter hoặc contract J1 có ảnh hưởng người dùng cần review phối hợp trước khi tích hợp.

## 7. Thứ tự triển khai, PR và lịch

Mỗi nhóm dưới đây phải chia tiếp thành MR nhỏ theo contract, domain/usecase, adapter và test khi cần; không coi một nhóm là một MR duy nhất. Mỗi MR additions + deletions ≤400, tính cả docs/config/fixture. Commit `w3: <mô tả ngắn>`, viết thường, ≤72 ký tự; nhánh mới từ develop mới nhất cho mỗi task, không code tiếp trên nhánh đã mở/merge MR.

| Thứ tự | Nhóm việc | Phụ thuộc và kiểm chứng |
|---|---|---|
| A | Contract API, auth/scope, metadata và fixture | Review J1; test ba scope mode và SQL grant trước endpoint |
| B | Action List/cursor/sort, PATCH adapter và CSV | A; trạng thái/audit/idempotency/quyền ghi không regression |
| C | Request hourly/top-errors và telemetry daily/MISSING | A; scope/raw percentile/NULL/revision khớp SQL |
| D | Redis, hai endpoint, event invalidation và fallback | B/C; outage, đổi quyền, correction/backfill có test |
| E | Bốn rule J2, persistence/scheduling và runbook | C và scope contract; production replay, bình thường không bắn |
| F | Materialized view, Parquet và dictionary | Query đã đúng; số migration phối hợp, export round-trip |
| G | A/B/C, report chất lượng alert và demo Expected | D/E/F; test regression và artifact thật |

| Ngày | Trọng tâm J2 | Mốc kiểm chứng |
|---|---|---|
| T2 12/10 | Chốt A, bắt đầu B/C; kiểm tra runtime Redis/Parquet từ sớm | Contract rõ, auth/scope test; danh sách MR nhỏ và điểm phối hợp J1 |
| T3 13/10 | Hoàn thiện API đọc/ghi và CSV; bắt đầu D/E | API đúng SQL, cursor/whitelist, PATCH audit; cache và rule fixture chạy được |
| T4 14/10 | Cache/invalidation, bốn rule; Parquet/MV và review chéo | Redis fallback 200, no-alert/dedup/recovery; export đọc lại được; rehearsal benchmark |
| T5 15/10 | Hoàn thiện Expected, đo A/B/C khi ingest, sửa lỗi regression | Recall ≥60%, benchmark thật, lineage/scope đúng, report test và hướng dẫn demo |
| T6 16/10 | Demo/kiểm tra, chốt artifact và phần chưa đạt | Trình API, cache/outage, alert, export, SQL và số đo; báo rõ phần còn thiếu |

Nếu trễ, dừng mở rộng Strong và panel mới; ưu tiên các mốc Expected và checklist nộp. Không dùng kết quả giả, bỏ quyền/scope, hoặc coi code đã merge là bằng chứng nghiệm thu. Không tự tạo/merge MR hay deploy; commit+push khi người dùng yêu cầu, người dùng mở MR.

## 8. Definition of Done và bằng chứng

| ID | Kịch bản | Assert/bằng chứng cần có |
|---|---|---|
| W5-01 | API reports/Action List/telemetry | Đúng SQL/golden, metadata có nghĩa, dữ liệu rỗng/NULL, date/window cap và timeout 503 |
| W5-02 | Auth/scope ba mode và đường dẫn thay thế | 401/403; SELF_ONLY không có con, subtree không có sibling; GLOBAL nhiều roots, request chỉ thu hẹp; export/PATCH cùng policy |
| W5-03 | Cursor/sort và CSV | Sort sai/cursor sai 422; tie-break ổn định; không SQL injection, không trùng/bỏ dòng trên snapshot cố định; CSV vượt một page và escaping |
| W5-04 | PATCH Action List | Scope đúng case, actor server, transition/no-op/409, concurrent update và audit rollback/idempotency |
| W5-05 | Cache ≥2 API | Cold/warm đúng số và quyền; post-commit event invalidation; Redis lỗi vẫn 200, recovery không trả bản cũ |
| W5-06 | Materialized view | Query C cùng kết quả A; refresh/fallback/watermark đúng, scope/NULL/percentile không đổi |
| W5-07 | Bốn alert và runbook | Normal không bắn; incident bắn, dedup/cooldown/restart/recovery đúng; correction có semantics rõ |
| W5-08 | Replay chất lượng alert | TP/FP/FN và precision/recall/MTTD tổng/từng rule; recall tổng ≥60%, batch 02:00 và giới hạn được báo cáo |
| W5-09 | Parquet + dictionary | Reader đọc lại đúng schema/types/grain/count/value, ngày/scope/revision/lineage khớp SQL |
| W5-10 | Benchmark A/B/C khi ingest | Client ingest còn chạy, cùng workload; p95 API và cold/warm/fallback, freshness và mất/trùng/pending có số thật |
| W5-11 | Regression tích hợp | Unit/ArchUnit và PostgreSQL thật; replay/revision/lifecycle/backfill, reconciliation J1–J2, SQL Grafana liên quan xanh |

Nộp: report test/CI gắn commit; contract/dictionary; bốn runbook; fixture và số đo alert; `bench/result-w5.json` cùng lệnh/artifact; CSV/Parquet mẫu nhỏ hoặc checksum/count ngoài Git; hướng dẫn Grafana/API/SQL và giới hạn chưa đạt. File benchmark tuần 4 chỉ được format ở MR kế hoạch, không tái diễn giải thành run tuần 5.

Demo 10 phút: API và scope/cursor (2 phút), cache/invalidation/Redis fallback (2 phút), bốn alert/runbook và recall (2 phút), CSV/Parquet/SQL (2 phút), A/B/C khi ingest và regression (2 phút). Chạy load/outage dài trước trên stack riêng, trình artifact và lệnh tái lập trong demo.

## 9. Cập nhật triển khai J2 ngày 14/10

Các MR trước đã đưa API, scope, PATCH/audit/idempotency, CSV, Telemetry revision/cache vào develop. Hai MR cuối bổ sung Request ledger/cache, bốn rule/runbook/replay chất lượng, Telemetry MV, Parquet và benchmark HTTP khi ingest. Người dùng cho phép đúng hai MR còn lại với diff không giới hạn, rồi yêu cầu nhánh thứ hai nối từ MR 107; quy tắc chia MR 400 dòng ở lịch baseline phía trên được thay bằng chỉ dẫn này cho hai MR cuối.

Bảng W5-01–W5-11, artifact, lệnh demo, điều kiện nghiệm thu và phần chưa đạt Strong ở `docs/w5-j2-expected-handoff.md`. Kết quả J1 giữ riêng; không nhận phần J1 đã merge làm bằng chứng benchmark/alert của J2. Hai MR cần review/CI và merge theo thứ tự; triển khai/cron/backfill UAT vẫn thuộc bước phối hợp DevOps sau nghiệm thu.

# B2B Web Portal — Thiết kế frontend và phối hợp J1/J2

> **Cập nhật 06/10/2026 — Đề xuất đã dừng:** Theo yêu cầu Mentor, dùng Grafana sẵn có; không xây giao diện riêng trong Tuần 4. Nội dung bên dưới được giữ làm lịch sử đề xuất, không phải nhiệm vụ hay tiêu chí nghiệm thu hiện hành, cũng không mặc định chuyển sang Tuần 5.
> **Kế hoạch hiện hành:** [plan-w4.md](docs/plan-w4.md) chốt nhiệm vụ backend J1/J2 và cách demo bằng Grafana. Các lịch UI, PR frontend và T13–T14 trong đề xuất cũ bên dưới không còn áp dụng.

## 1. Phạm vi Tuần 4 và phần mở rộng

MVP Tuần 4 gồm hai màn hình chỉ đọc: Tổng quan chứa Fleet và khối Telemetry; Ca lỗi chứa bảng Error Cases. Dữ liệu lấy từ REST API thật. J2 triển khai frontend; J1 phối hợp chốt Fleet contract và đối soát số liệu. Đây là UI demo nội bộ; bộ lọc scope chưa được coi là cơ chế xác thực/phân quyền người dùng.

| Tuần 4 phải hoàn thành | Mở rộng Tuần 5, sau khi chốt API và người phụ trách |
|---|---|
| Fleet KPI và bảng scope; nhập/chọn ngày và scope rõ ràng | Tenant tree động, API liệt kê tenant và phạm vi được phép |
| Telemetry: tổng xe, xe gửi tin, reporting rate, SoH trung bình | Trend chart, trang pin chi tiết và số xe vượt ngưỡng nếu API cung cấp |
| Error Cases chỉ đọc, lọc component | Cursor pagination, lọc ngày/scope nếu backend có contract phù hợp |
| Vite :3001, proxy `/reports`, loading/empty/error/retry, refresh | Nginx/Docker/service `web`, triển khai hosting theo DevOps |
| Demo correction → rebuild D → refresh và đối soát trước/sau | Data-status/ngày build mới nhất, Org/User, auth người dùng |

MVP không có nút đổi trạng thái, backfill/replay hoặc CRUD dữ liệu nguồn. Credential vận hành chỉ dùng ở script/CLI phía server. Thao tác ghi qua Portal được xem xét sau khi backend có quyền, actor và audit phù hợp; không mặc định đưa token nội bộ vào browser.

## 2. Kiến trúc và công nghệ

```mermaid
flowchart LR
    Browser["Browser"] --> Vite["Vite :3001 / React UI"]
    Vite -->|"Proxy GET /reports/*"| API["Spring Boot :8080"]
    API --> Reports[("rpt.* / ops.error_case")]
    Operator["Script/CLI vận hành"] -->|"Correction / rebuild có quyền"| Backend["Ingest và pipeline"]
    Backend --> Reports
```

- React + TypeScript + Vite, Ant Design, native `fetch`; Dayjs cho định dạng ngày/giờ nếu cần. Chốt phiên bản và lockfile trong PR scaffold; chưa có frontend/package scripts trên baseline.
- Tuần 4 dùng URL search params và state/hook gọn cho request. TanStack Query, ECharts và bộ E2E tự động là lựa chọn mở rộng; không cần cài trước khi có nhu cầu cụ thể.
- Browser gọi đường dẫn tương đối `/reports/...`. Vite proxy tới `http://localhost:8080` khi Vite chạy trên host; nếu chạy trong container thì dùng DNS service backend tương ứng. Proxy giữ nguyên path; ghi target thật trong README, không gửi browser tới DNS nội bộ `app`.
- Backend khởi chạy theo hướng dẫn repo; frontend có lệnh riêng. Tuần 4 chưa cam kết `docker compose up` sẽ khởi chạy service `web`; Nginx/Compose được làm và kiểm tra riêng ở Tuần 5.

## 3. Hợp đồng API phải chốt trước tích hợp

### 3.1. Endpoint và chuẩn hóa contract

| Endpoint GET | Contract chốt chính thức cho Tuần 4 | Ghi chú tích hợp & fallback |
|---|---|---|
| `/reports/fleet-overview` | `date` và `scope_path` bắt buộc; trả list 17 field `snake_case` | J1 phụ trách; contract đọc hiện tại giữ nguyên |
| `/reports/telemetry-overview` | `date` và `scope_path`; trả list `snake_case` đồng bộ (`rollup_date`, `scope_path`, `vehicles_total`, `vehicles_reporting`, `reporting_rate_pct`, `avg_soh_pct`) | Chốt chuẩn mảng trực tiếp & `snake_case` giống Fleet; adapter UI hỗ trợ fallback nếu baseline cũ trả `{data, meta}` hoặc `camelCase` |
| `/reports/error-cases` | `scope_path` bắt buộc, `component` tùy chọn; trả list `snake_case` (`error_code`, `occurrence_count`, `first_seen_at`, `assignee_user_id`, ...) | List trực tiếp, filter theo component |

Thống nhất contract cả ba API trả về mảng trực tiếp và sử dụng `snake_case`. Frontend xây dựng adapter client chuẩn hóa dữ liệu, đồng thời có cơ chế phòng thủ tự nhận diện `res.data ?? res` và fallback `camelCase` để tương thích mượt mà trong quá trình phát triển.

Tuần 5: hai API J2 cũ yêu cầu bearer token từ `REPORT_API_TOKENS` và scope được cấp quyền. Grafana đọc datasource PostgreSQL trực tiếp, không inject token API vào dashboard.

### 3.2. Field, kiểu và đơn vị

| Fleet JSON | Kiểu / ý nghĩa |
|---|---|
| `snapshot_date`, `scope_path` | String ngày `YYYY-MM-DD`, string đường dẫn scope |
| `total_vehicles`, `operational_count`, `maintenance_count`, `retired_count` | Number nguyên, số xe theo từng trạng thái |
| `assigned_count`, `unassigned_count`, `unassigned_over_7d` | Number nguyên, số xe gán/chưa gán/tồn đọng |
| `added_1d`, `removed_1d`, `added_7d`, `removed_7d` | Number nguyên hoặc null khi thiếu mốc đối chiếu |
| `total_drivers`, `drivers_active`, `drivers_unassigned` | Number nguyên, số tài xế |
| `active_rate` | Number hoặc null; tỷ lệ 0–1, format phần trăm bằng cách nhân 100 |

| Telemetry JSON item | Kiểu / ý nghĩa |
|---|---|
| `id`, `rollup_date`, `scope_path` | String ID, ngày báo cáo và scope |
| `vehicles_total`, `vehicles_reporting` | Number nguyên, tổng xe và xe gửi tin |
| `reporting_rate_pct` | Number đã là phần trăm 0–100; không nhân 100 thêm |
| `avg_soh_pct` | Number phần trăm hoặc null |

Error Cases giữ `id`, `fingerprint`, `source`, `component`, `severity`, `status` ở cả hai phiên bản. Baseline có `errorCode`, `occurrenceCount`, `firstSeenAt`, `lastSeenAt`; workspace tương ứng là `error_code`, `occurrence_count`, `first_seen_at`, `last_seen_at`. Thời điểm là string ISO timestamp; count là number nguyên. Các field assignee/due/resolution trong workspace có thể null và chưa phải điều kiện để bảng MVP hoạt động. Component adapter ánh xạ về model UI thống nhất theo contract đã chốt.

Error wrapper xử lý HTTP status, `message`, `errors`, `trace_id`/header `X-Trace-Id` nếu response có; fallback thông báo rõ khi lỗi mạng hoặc body không phải JSON. Không giả định mọi lỗi từ filter/proxy đều theo `ErrorEnvelopeResponse`.

## 4. Màn hình và ngữ nghĩa dữ liệu

### 4.1. Tổng quan Fleet + Telemetry

- Filter URL dùng `date=YYYY-MM-DD&scope_path=...`; ngày/scope ban đầu lấy từ URL hoặc cấu hình demo đã build được ghi trong README. Người dùng có thể đổi và chia sẻ link. Tuần 4 chưa phụ thuộc `/reports/data-status`, `/reports/tenants` hoặc API trend chưa có.
- Fleet hiển thị tổng xe, active rate, số xe vận hành/bảo dưỡng/thu hồi và chưa gán trên 7 ngày; bảng giữ từng scope mà API trả về. KPI lấy đúng dòng `scope_path` đang chọn, không cộng node cha với node con. Không có dòng đúng scope thì hiện thông báo, không tự thay bằng dòng khác.
- Telemetry đặt cạnh Fleet, dùng chung ngày/scope: tổng xe, xe gửi tin, reporting rate và SoH trung bình. Chọn đúng dòng `scopePath`; không lấy trung bình tỷ lệ của các scope. Hai khối tải độc lập và có trạng thái lỗi riêng; dữ liệu hiển thị phải thuộc filter hiện tại.
- Ghi rõ **Ngày báo cáo** và **Tải dữ liệu lúc**. `meta.data_as_of` trong workspace được gán lúc tạo response, chưa phải thời điểm job build xong; không dùng làm bằng chứng dữ liệu mới nhất hoặc trạng thái job.
- Nút Làm mới tải lại Fleet và Telemetry cho filter hiện tại; tránh response của request cũ ghi đè khi đổi filter nhanh (abort hoặc kiểm tra request key). Không polling mặc định; refresh sau rebuild và báo lỗi nếu lần tải mới thất bại.

### 4.2. Ca lỗi

- Filter riêng `component` lưu trên URL; không gắn date/scope của Tổng quan lên truy vấn ca lỗi khi backend chưa hỗ trợ.
- Bảng có fingerprint rút gọn, source/component/error code, badge severity/status, occurrence count và lần đầu/lần cuối gặp. Giữ ID làm row key và cho xem fingerprint đầy đủ.
- Có thể phân trang/sắp xếp trên tập dữ liệu đã tải ở client; ghi rõ đây là phân trang client nếu API còn trả toàn bộ danh sách. Empty state phân biệt chưa có lỗi phù hợp với request thất bại.

### 4.3. Quy tắc hiển thị chung

- `null` hiển thị `—`, count 0 hợp lệ vẫn hiển thị 0. Khi mẫu số bằng 0, active/reporting rate hiển thị `—`; response list rỗng không được dựng KPI bằng số 0.
- Ngày báo cáo là date-only, không chuyển qua UTC gây lệch ngày. Timestamp hiển thị theo `Asia/Ho_Chi_Minh`; giữ giá trị gốc khi gửi/truy vấn.
- Có loading, empty, error và retry; lỗi có trace ID nếu backend cung cấp. Tỷ lệ dùng đúng đơn vị của từng DTO; màu ngưỡng reporting rate chỉ thêm sau khi chốt cùng backend/Grafana.
- Thiết kế ưu tiên desktop demo: layout thống nhất, nhãn tiếng Việt, đơn vị rõ, bảng đọc được. Chart trang trí và trang chưa có API không nằm trong MVP.

## 5. Demo dữ liệu muộn và nghiệm thu

1. Dựng DB test riêng, build ngày D/scope và revision đầu; ghi KPI Fleet/Telemetry cùng response API trước correction.
2. Script/CLI vận hành gửi fixture correction làm thay đổi SoH hoặc số xe báo tin. `occurred_at` thuộc D; thời điểm nhận tại D+1 được kiểm soát bằng clock/fixture theo plan. Không gửi credential vận hành từ UI.
3. Đợi pipeline rebuild D thành công và xác nhận run ID; bấm Làm mới trên đúng D/scope. KPI mới phải khớp API/DB, Fleet vẫn đúng theo tập dữ liệu nguồn.
4. Query/test chứng minh revision cũ và lineage giữ nguyên; replay cùng correction không sinh revision thừa hoặc đổi kết quả. UI chỉ thể hiện báo cáo sau rebuild, không tự chứng minh lịch sử revision.
5. Lưu script/lệnh reset, response mẫu, event/run ID, ảnh trước/sau và query/test đối soát. Rehearsal trước demo; kịch bản dài dùng artifact từ run thật kèm lệnh tái lập.

T13–T14 trong [plan Tuần 4](docs/plan-w4.md) là tiêu chí nghiệm thu chính thức. Khi triển khai phải có scripts type-check/build và README chạy UI; smoke bằng browser thật cho proxy, filter URL, null/mẫu số 0, loading/empty/error/retry và refresh. Fixture component test lấy từ response API thật hoặc DTO đã chốt; mock chỉ phục vụ phát triển, không thay bằng chứng tích hợp. Gate JaCoCo backend theo plan, chưa tự áp cùng ngưỡng cho frontend.

## 6. Lịch và phối hợp J1/J2

| Ngày | J2 frontend | J1 phối hợp / kết quả cần chốt |
|---|---|---|
| T2 05/10 | Chốt DTO Fleet/Telemetry/Error Cases và phiên bản backend | Xác nhận Fleet field/đơn vị, query date/scope và dữ liệu demo |
| T3 06/10 | 45–60 phút dựng React/TypeScript/Vite, layout và proxy :3001 | Review query scope; UI gọi được một API thật |
| T4 07/10 | 45–60 phút API client/types/filter URL; đọc cả ba API; fixture correction | Chuẩn bị số liệu Fleet, review response/ngữ nghĩa null và đối chiếu DB |
| T5 08/10 chiều | 13:30–14:45 Fleet; 14:45–15:30 Telemetry; 15:30–16:15 ca lỗi; 16:15–17:30 xử lý trạng thái, build/README và diễn tập | Đối soát Fleet/Telemetry cùng ngày/scope và KPI trước/sau; smoke T13–T14 |
| T6 09/10 | Sửa lỗi còn lại, nghiệm thu và demo theo plan | Review kết quả, bằng chứng revision và chốt backlog |

Checklist J1 review: Fleet DTO/query; chọn đúng scope và tránh đếm cha/con; ratio/null; dữ liệu demo trước/sau; kết quả đối chiếu Fleet–Telemetry cùng ngày/scope. J2 chịu trách nhiệm Telemetry/Error contract, frontend và script correction. Phạm vi/ngày giờ thay đổi phải sửa cả file này và plan.

## 7. Chia PR và tài liệu GitLab

- Chia nhóm PR theo scaffold/API client/proxy, Fleet, Telemetry, Error Cases/trạng thái và hướng dẫn/demo. Mỗi PR build được và có kiểm chứng phù hợp; tổng additions + deletions ≤400 dòng, tính cả test/config/docs/lockfile theo quy định repo. Không cam kết số LOC trước khi có diff.
- Làm trên feature branch; MR có đủ Làm gì / Vì sao / Test thế nào / Còn chưa chắc / Notes dùng AI; J1 review trước Mentor. Khi DTO thay đổi, backend và frontend phải chốt cách triển khai tương thích trong MR.
- Đưa `frontend.md` và `docs/plan-w4.md` lên GitLab để J1 theo dõi contract và lịch. Link hai tài liệu trong MR, ghi rõ baseline và phần dự kiến; chưa đánh dấu approved/done khi chưa có bằng chứng. Chia MR nếu tổng diff vượt 400 dòng.

## 8. Backlog Tuần 5

Tenant/data-status/trend và Org/User cần J1 phối hợp chốt API; Telemetry chi tiết và server pagination Error Cases do J2 đề xuất. Nginx/Compose, auth người dùng và các thao tác ghi có quyền/audit được lên lịch riêng. Đây là backlog để review, chưa cam kết ngày hoàn thành hoặc giả định các API đã tồn tại. Khi triển khai decision mới, ghi giả định vào `docs/decisions/` theo quy định; repo hiện chưa có Decision 009 được ghi nhận/phê duyệt.

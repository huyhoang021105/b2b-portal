# Runbook alert J1

Mỗi rule trong `AlertRule` có đúng một runbook ở đây, cùng tên với `rule_id`. `RunbookCoverageTest` sẽ fail nếu
có rule nào thiếu file. Cách đo chất lượng rule: [docs/alerts/metrics.md](../alerts/metrics.md).

| Rule | Bắn khi | Runbook |
|---|---|---|
| F1 | Dữ liệu D−1 chưa có sau 04:00, dù pipeline đã chạy | [F1_DATA_LATE](F1_DATA_LATE.md) |
| F2 | Job lỗi 2 lần liên tiếp | [F2_JOB_FAILING](F2_JOB_FAILING.md) |
| F3 | Pipeline không chạy cho D−1 sau 02:30 | [F3_JOB_NOT_RUN](F3_JOB_NOT_RUN.md) |
| D1 | `unassigned_over_7d` tăng vọt 2 ngày liền | [D1_UNASSIGNED_SPIKE](D1_UNASSIGNED_SPIKE.md) |
| D2 | `removed_1d` bất thường | [D2_REMOVED_SPIKE](D2_REMOVED_SPIKE.md) |
| D3 | Tổng xe J1 khác J2 | [D3_FLEET_TELEMETRY_MISMATCH](D3_FLEET_TELEMETRY_MISMATCH.md) |

## Bật vòng đánh giá

`ALERTS_EVALUATION_ENABLED=true` (mặc định tắt). Cứ 15 phút, dưới khoá ShedLock `alert-evaluation`, vòng đánh giá
chạy các rule dữ liệu trên 7 ngày đã build gần nhất rồi đến rule freshness. Dữ liệu demo là dữ liệu lịch sử
(08–09/2026), nên khi bật trên stack demo thì F3 sẽ bắn ngay. Đây là hành vi đúng, không phải lỗi.

## Xem alert

```sql
-- Alert đang mở
SELECT rule_id, scope_key, opened_at, last_seen_at, occurrences, detail, runbook
FROM ops.alert WHERE status = 'OPEN' ORDER BY opened_at;

-- Lịch sử một rule: thời gian từ lúc mở tới lúc đóng
SELECT scope_key, opened_at, resolved_at, resolved_at - opened_at AS duration, occurrences
FROM ops.alert WHERE rule_id = 'D2_REMOVED_SPIKE' ORDER BY opened_at DESC LIMIT 20;

-- Trạng thái bộ đếm (vì sao chưa bắn / chưa đóng)
SELECT * FROM ops.alert_state WHERE rule_id = 'D1_UNASSIGNED_SPIKE' ORDER BY scope_key;
```

Freshness theo thời gian thực: `curl -s localhost:8080/_meta/freshness`.

## Quy ước chung

- Alert **tự đóng** khi rule hết vi phạm đủ số lần `recovery`. Không xoá hay sửa tay dòng `ops.alert`.
- Sau khi sửa dữ liệu của ngày D, phải chạy lại **D..L** (decision 009 C1), không chỉ D. Dùng
  `POST /internal/jobs/pipeline/replay` (tối đa 30 ngày mỗi lần, cần `JOBS_REPLAY_ENABLED=true` và
  `BACKFILL_TOKEN`), theo thứ tự ngày tăng dần.
- Không dán token, email hay payload thô vào ticket hoặc chat.

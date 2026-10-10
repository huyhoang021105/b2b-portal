-- V22__ops_alert.sql: trạng thái và lịch sử alert của các rule J1 (AlertRule, docs/alerts/metrics.md).
-- V21 đã được J2 dùng; bản J1 này là V22.

-- Một dòng cho mỗi (rule, scope): bộ nhớ của RuleEvaluator giữa hai lần đánh giá.
-- last_observed_at làm việc đánh giá lại cùng một quan sát không đổi gì (idempotent).
CREATE TABLE ops.alert_state (
    rule_id          VARCHAR(50)  NOT NULL,
    scope_key        TEXT         NOT NULL,
    is_open          BOOLEAN      NOT NULL,
    breach_streak    INTEGER      NOT NULL CHECK (breach_streak >= 0),
    ok_streak        INTEGER      NOT NULL CHECK (ok_streak >= 0),
    cooldown_until   TIMESTAMPTZ,
    last_observed_at TIMESTAMPTZ,
    updated_at       TIMESTAMPTZ  NOT NULL DEFAULT now(),
    PRIMARY KEY (rule_id, scope_key)
);

-- Mỗi lần bắn là một dòng; đóng thì giữ lại làm lịch sử (đo MTTD, vấn đáp sự cố).
CREATE TABLE ops.alert (
    id           UUID         PRIMARY KEY,
    rule_id      VARCHAR(50)  NOT NULL,
    scope_key    TEXT         NOT NULL,
    status       VARCHAR(10)  NOT NULL CHECK (status IN ('OPEN', 'RESOLVED')),
    -- Thời điểm của quan sát (ngày dữ liệu hoặc lần kiểm tra), không phải lúc ghi dòng.
    opened_at    TIMESTAMPTZ  NOT NULL,
    last_seen_at TIMESTAMPTZ  NOT NULL,
    resolved_at  TIMESTAMPTZ,
    -- Số quan sát vi phạm trong lúc alert mở.
    occurrences  INTEGER      NOT NULL CHECK (occurrences >= 1),
    detail       TEXT,
    runbook      TEXT         NOT NULL,
    created_at   TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT alert_resolved_consistency CHECK ((status = 'OPEN') = (resolved_at IS NULL))
);

-- Chống trùng ở tầng DB: mỗi (rule, scope) có nhiều nhất một alert đang mở.
CREATE UNIQUE INDEX uq_alert_open_rule_scope ON ops.alert (rule_id, scope_key) WHERE status = 'OPEN';
CREATE INDEX idx_alert_rule_scope_opened ON ops.alert (rule_id, scope_key, opened_at DESC);

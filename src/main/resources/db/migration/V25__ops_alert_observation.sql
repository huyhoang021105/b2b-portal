-- V25__ops_alert_observation.sql: lịch sử quan sát của alert, để đánh giá lại khi một ngày cũ được sửa.
-- Số V25 do J1 nhận khi phối hợp với J2 (docs/w5-dataset-version-contract.md); J2 dùng từ V26.

-- Một dòng cho mỗi (rule, scope, thời điểm quan sát); quan sát lại cùng thời điểm thì ghi đè signal/detail.
-- Quan sát mới hơn last_observed_at đi đường thường; cũ hơn mà khác signal (correction/backfill) thì
-- AlertStore replay toàn bộ lịch sử của (rule, scope) này rồi mở/đóng ops.alert theo kết quả.
CREATE TABLE ops.alert_observation (
    rule_id     VARCHAR(50)  NOT NULL,
    scope_key   TEXT         NOT NULL,
    observed_at TIMESTAMPTZ  NOT NULL,
    signal      VARCHAR(20)  NOT NULL CHECK (signal IN ('BREACH', 'OK', 'LOW_SAMPLE', 'ABSENT')),
    detail      TEXT,
    recorded_at TIMESTAMPTZ  NOT NULL DEFAULT now(),
    PRIMARY KEY (rule_id, scope_key, observed_at)
);

-- State có từ trước V25 không có lịch sử ở bảng trên: replay sẽ bắt đầu sai từ INITIAL và có thể đóng nhầm
-- alert đang mở. Đánh dấu không replay được; correction trên các (rule, scope) này bị bỏ qua như trước V25.
ALTER TABLE ops.alert_state ADD COLUMN replayable BOOLEAN NOT NULL DEFAULT true;
UPDATE ops.alert_state SET replayable = false;

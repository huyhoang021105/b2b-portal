-- V24__ops_dataset_revision.sql: committed dataset revision dùng chung J1/J2 (docs/w5-dataset-version-contract.md).
-- Số V24 do J1 nhận khi phối hợp với J2; J2 dùng từ V26.

-- Một dòng cho mỗi (dataset, ngày). Writer tăng revision trong CHÍNH transaction ghi dữ liệu,
-- nên rollback thì revision không tăng; RUNNING/FAILED của job không chạm bảng này.
-- dataset là tên job ghi ra dữ liệu (vd. fleet_daily_rollup), khớp ops.job_run_log.job_name.
-- Không xoá dòng: reader cộng revision theo khoảng ngày, xoá sẽ làm tổng giảm và lặp lại version cũ.
CREATE TABLE ops.dataset_revision (
    dataset      VARCHAR(100) NOT NULL,
    target_date  DATE         NOT NULL,
    revision     BIGINT       NOT NULL CHECK (revision >= 1),
    -- clock_timestamp() lúc ghi, trong transaction commit dữ liệu (≤ thời điểm commit thật).
    committed_at TIMESTAMPTZ  NOT NULL,
    PRIMARY KEY (dataset, target_date)
);

COMMENT ON TABLE ops.dataset_revision IS
    'Số lần ghi đã commit của mỗi dataset theo ngày; version/watermark dùng chung cho cache, cursor và meta.revision.';

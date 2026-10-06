ALTER TABLE ops.error_case ADD COLUMN tenant_path ltree;
CREATE TABLE ops.error_case_event (
    event_id UUID PRIMARY KEY REFERENCES ops.ingest_event(event_id),
    case_id VARCHAR(50) REFERENCES ops.error_case(id),
    handled_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    disposition VARCHAR(20) NOT NULL CHECK (disposition IN ('APPLIED', 'IGNORED'))
);
CREATE TABLE ops.error_case_audit (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    case_id VARCHAR(50) NOT NULL REFERENCES ops.error_case(id),
    request_id UUID NOT NULL,
    kind VARCHAR(10) NOT NULL CHECK (kind IN ('COMMAND', 'EVENT')),
    actor VARCHAR(100) NOT NULL,
    trace_id VARCHAR(64),
    command_hash VARCHAR(64) NOT NULL,
    before_state JSONB,
    after_state JSONB NOT NULL,
    occurred_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    UNIQUE (kind, request_id)
);
CREATE INDEX ON ops.error_case_event(case_id);
CREATE INDEX ON ops.error_case_audit(case_id, occurred_at);
CREATE TABLE ops.error_case_command (
    request_id UUID PRIMARY KEY,
    case_id VARCHAR(50) NOT NULL REFERENCES ops.error_case(id),
    command_hash VARCHAR(64) NOT NULL,
    result_state JSONB NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp()
);

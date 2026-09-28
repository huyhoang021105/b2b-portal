-- V8__ops_ingest_event.sql
-- Ingestion raw event storage for b2b-ingest (POST /api/v1/events)

CREATE TABLE IF NOT EXISTS ops.ingest_event (
    event_id    UUID PRIMARY KEY,
    occurred_at TIMESTAMPTZ NOT NULL,
    event_type  VARCHAR(50) NOT NULL,
    tenant_path ltree,
    payload     JSONB NOT NULL,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX IF NOT EXISTS idx_ingest_event_type_time 
    ON ops.ingest_event (event_type, occurred_at);

CREATE INDEX IF NOT EXISTS idx_ingest_event_tenant_path 
    ON ops.ingest_event USING gist (tenant_path);

COMMENT ON TABLE ops.ingest_event IS 'Raw ingested business events received via /api/v1/events';
COMMENT ON COLUMN ops.ingest_event.event_id IS 'Unique identifier of the event for at-least-once idempotent upsert';
COMMENT ON COLUMN ops.ingest_event.occurred_at IS 'Timestamp when the business event occurred';
COMMENT ON COLUMN ops.ingest_event.event_type IS 'Type of event: vehicle.state.changed, telemetry.ping, ops.error';
COMMENT ON COLUMN ops.ingest_event.tenant_path IS 'Scope path in ltree format';
COMMENT ON COLUMN ops.ingest_event.payload IS 'Raw event payload JSON';

ALTER TABLE ops.error_case_event DROP CONSTRAINT error_case_event_disposition_check;
ALTER TABLE ops.error_case_event ADD COLUMN reason VARCHAR(100);
ALTER TABLE ops.error_case_event ADD CONSTRAINT error_case_event_disposition_check
    CHECK (disposition IN ('APPLIED', 'IGNORED', 'FAILED'));
ALTER TABLE ops.error_case_audit DROP CONSTRAINT error_case_audit_kind_check;
ALTER TABLE ops.error_case_audit ADD CONSTRAINT error_case_audit_kind_check CHECK (kind IN ('COMMAND', 'EVENT', 'REPAIR'));

-- Keep historical audit evidence. Move wrongly attributed events into a replayable state.
CREATE TEMP TABLE mixed_error_cases ON COMMIT DROP AS
SELECT l.case_id, to_jsonb(c) AS before_state
FROM ops.error_case_event l JOIN ops.ingest_event e USING (event_id)
JOIN ops.error_case c ON c.id = l.case_id
WHERE l.disposition = 'APPLIED'
GROUP BY l.case_id, c.id HAVING count(DISTINCT e.tenant_path) > 1;
UPDATE ops.error_case_event l SET case_id = NULL, disposition = 'FAILED', reason = 'TENANT_ISOLATION_REPAIR'
FROM ops.ingest_event e, ops.error_case c, mixed_error_cases m
WHERE l.event_id = e.event_id AND l.case_id = c.id AND c.id = m.case_id
    AND e.tenant_path IS DISTINCT FROM c.tenant_path;
UPDATE ops.error_case c SET occurrence_count = s.n, first_seen_at = s.first_seen,
    last_seen_at = s.last_seen, updated_at = clock_timestamp()
FROM (SELECT l.case_id, count(*)::integer n, min(e.occurred_at) first_seen, max(e.occurred_at) last_seen
    FROM ops.error_case_event l JOIN ops.ingest_event e USING (event_id)
    WHERE l.disposition = 'APPLIED' GROUP BY l.case_id) s, mixed_error_cases m
WHERE c.id = s.case_id AND c.id = m.case_id;

DROP INDEX ops.uq_error_case_active_fingerprint;
-- Same tenant-scoped algorithm as ErrorOccurrence; NULL-tenant seed cases stay separate.
UPDATE ops.error_case SET fingerprint = left(encode(sha256(convert_to(
    tenant_path::text || ':' || fingerprint, 'UTF8')), 'hex'), 32)
WHERE tenant_path IS NOT NULL;
CREATE UNIQUE INDEX uq_error_case_active_fingerprint ON ops.error_case (tenant_path, fingerprint)
    NULLS NOT DISTINCT WHERE status NOT IN ('RESOLVED', 'WONT_FIX');
INSERT INTO ops.error_case_audit(case_id, request_id, kind, actor, command_hash, before_state, after_state)
SELECT c.id, gen_random_uuid(), 'REPAIR', 'tenant-isolation-migration', c.fingerprint, m.before_state, to_jsonb(c)
FROM mixed_error_cases m JOIN ops.error_case c ON c.id = m.case_id;
-- Cached responses must not continue exposing counts from other tenants after the repair.
UPDATE ops.error_case_command cmd SET result_state = cmd.result_state || jsonb_build_object(
    'fingerprint', c.fingerprint, 'occurrenceCount', c.occurrence_count,
    'firstSeenAt', c.first_seen_at, 'lastSeenAt', c.last_seen_at)
FROM ops.error_case c, mixed_error_cases m WHERE cmd.case_id = c.id AND c.id = m.case_id;

-- V18__ops_ingest_event_vehicle_state_indexes.sql
-- Two indexes on ops.ingest_event (owned by J2) for the J1 vehicle snapshot job (decision 008,
-- Phase 6). Kept in its own migration so J2 can review it apart from the J1 table changes (V17).
-- Evidence: docs/explain-w3-j1.md (EXPLAIN (ANALYZE, BUFFERS) before/after, bench/explain/).

-- 1. Partial + expression index for the snapshot read (PostgresVehicleStateSourceAdapter):
--      SELECT DISTINCT ON (CAST(payload->>'vehicle_id' AS bigint)) ...
--      WHERE event_type = 'vehicle.state.changed' AND occurred_at < :dayEnd ...
--      ORDER BY CAST(payload->>'vehicle_id' AS bigint), occurred_at DESC, event_id DESC
--    The keys are exactly the ORDER BY, so the rows come out already sorted: DISTINCT ON keeps the
--    first row per vehicle without a sort over every event. Partial: only vehicle.state.changed rows
--    are indexed; telemetry.ping and ops.error (most of the table) are left out.
--    Note for ingest: the expression is evaluated on INSERT, so a vehicle.state.changed event whose
--    vehicle_id is not an integer is now rejected by the DB. Such an event already breaks the contract
--    (decision 007 section 3); ingest should reject it earlier with 422 (decision 007 section 6).
CREATE INDEX IF NOT EXISTS idx_ingest_event_vehicle_state_last
    ON ops.ingest_event (((payload->>'vehicle_id')::bigint), occurred_at DESC, event_id DESC)
    WHERE event_type = 'vehicle.state.changed';

-- 2. BRIN on occurred_at: a few pages per 128-block range (min/max of each range) instead of one
--    entry per row, for "events up to / between dates" scans on an append-only table.
--    Only useful while rows sit on disk roughly in occurred_at order (pg_stats.correlation near 1),
--    which holds for a live stream. The demo client shuffles its 30-day replay, so on demo data the
--    correlation is near 0 and the planner rightly ignores this index (docs/explain-w3-j1.md).
CREATE INDEX IF NOT EXISTS idx_ingest_event_occurred_at_brin
    ON ops.ingest_event USING brin (occurred_at);

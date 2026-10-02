-- V18__ops_ingest_event_vehicle_state_indexes.sql
-- Index on ops.ingest_event (owned by J2) for date-range reads of the event log (decision 008,
-- Phase 6). Kept in its own migration so J2 can review it apart from the J1 table changes (V17).
-- Evidence: docs/explain-w3-j1.md (EXPLAIN (ANALYZE, BUFFERS) before/after, bench/explain/).
--
-- A partial + expression index on ((payload->>'vehicle_id')::bigint, occurred_at DESC, event_id DESC)
-- for the snapshot job's DISTINCT ON was measured and left out: the planner did not use it (the read
-- covers most vehicle events, so a sequential read + sort is cheaper), and evaluating the cast on every
-- INSERT would turn an event with a non-integer vehicle_id into a 500 at ingest.

-- BRIN on occurred_at: a few pages per 128-block range (min/max of each range) instead of one entry per
-- row, for "events up to / between dates" scans on an append-only table. Measured on 2.6M events:
-- one-day count 627.7 ms -> 12.6 ms. Only useful while rows sit on disk roughly in occurred_at order
-- (pg_stats.correlation near 1), which holds for a live stream. The demo client shuffles its 30-day
-- replay, so on demo data the correlation is near 0 and the planner rightly ignores this index.
CREATE INDEX IF NOT EXISTS idx_ingest_event_occurred_at_brin
    ON ops.ingest_event USING brin (occurred_at);

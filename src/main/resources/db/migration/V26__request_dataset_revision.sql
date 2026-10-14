-- J2 allocation starts at V26 (shared dataset version contract).
-- One increment per changed day per statement, including direct writes to existing partitions.
CREATE FUNCTION ops.bump_request_days(days date[]) RETURNS void LANGUAGE plpgsql AS $$
DECLARE d date;
BEGIN
  FOR d IN SELECT DISTINCT unnest(days) ORDER BY 1 LOOP
    INSERT INTO ops.dataset_revision(dataset, target_date, revision, committed_at)
    VALUES ('request_log', d, 1, clock_timestamp())
    ON CONFLICT (dataset, target_date) DO UPDATE
    SET revision = ops.dataset_revision.revision + 1, committed_at = clock_timestamp();
  END LOOP;
END $$;

CREATE FUNCTION ops.request_revision_changed() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE days date[];
BEGIN
  IF TG_OP = 'INSERT' THEN
    SELECT array_agg(DISTINCT (occurred_at AT TIME ZONE 'Asia/Ho_Chi_Minh')::date) INTO days FROM new_rows;
  ELSIF TG_OP = 'DELETE' THEN
    SELECT array_agg(DISTINCT (occurred_at AT TIME ZONE 'Asia/Ho_Chi_Minh')::date) INTO days FROM old_rows;
  ELSE
    SELECT array_agg(DISTINCT changed_day) INTO days FROM (
      SELECT (occurred_at AT TIME ZONE 'Asia/Ho_Chi_Minh')::date AS changed_day FROM old_rows
      UNION SELECT (occurred_at AT TIME ZONE 'Asia/Ho_Chi_Minh')::date FROM new_rows
    ) changed;
  END IF;
  PERFORM ops.bump_request_days(days);
  RETURN NULL;
END $$;

CREATE FUNCTION ops.request_revision_truncated() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE days date[];
BEGIN
  EXECUTE format('SELECT array_agg(DISTINCT (occurred_at AT TIME ZONE %L)::date) FROM %s',
                 'Asia/Ho_Chi_Minh', TG_RELID::regclass) INTO days;
  PERFORM ops.bump_request_days(days);
  RETURN NULL;
END $$;

-- Call this when adding a future partition if a loader writes directly to that partition.
-- Normal writers target the parent, whose transition table includes all affected partitions.
CREATE FUNCTION ops.install_request_revision_triggers(target regclass) RETURNS void LANGUAGE plpgsql AS $$
BEGIN
  EXECUTE format('CREATE TRIGGER request_revision_insert AFTER INSERT ON %s REFERENCING NEW TABLE AS new_rows FOR EACH STATEMENT EXECUTE FUNCTION ops.request_revision_changed()', target);
  EXECUTE format('CREATE TRIGGER request_revision_update AFTER UPDATE ON %s REFERENCING OLD TABLE AS old_rows NEW TABLE AS new_rows FOR EACH STATEMENT EXECUTE FUNCTION ops.request_revision_changed()', target);
  EXECUTE format('CREATE TRIGGER request_revision_delete AFTER DELETE ON %s REFERENCING OLD TABLE AS old_rows FOR EACH STATEMENT EXECUTE FUNCTION ops.request_revision_changed()', target);
  EXECUTE format('CREATE TRIGGER request_revision_truncate BEFORE TRUNCATE ON %s FOR EACH STATEMENT EXECUTE FUNCTION ops.request_revision_truncated()', target);
END $$;

SELECT ops.install_request_revision_triggers(relid) FROM pg_partition_tree('ops.request_log');
SELECT ops.bump_request_days(array_agg(DISTINCT (occurred_at AT TIME ZONE 'Asia/Ho_Chi_Minh')::date))
FROM ops.request_log;

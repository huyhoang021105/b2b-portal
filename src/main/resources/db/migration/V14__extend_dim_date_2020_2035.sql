-- V14__extend_dim_date_2020_2035.sql
-- V13 only seeded dim_date for 2026; jobs and backfills need 2020-01-01 → 2035-12-31
-- (decision 008). Rows 2026 already exist and are left as they are (ON CONFLICT DO NOTHING).
--
-- iso_week = ISO 8601 week (EXTRACT(WEEK)), so 2021-01-01 is week 53 and 2024-12-30 is week 1.
-- year is the calendar year, not the ISO year. day_of_week: 1 = Monday … 7 = Sunday (ISODOW).
-- Same expressions as V13, so the 2026 rows and the new rows are computed identically.

INSERT INTO rpt.dim_date (date_actual, year, month, day, iso_week, day_of_week, is_weekend)
SELECT
    d::date,
    EXTRACT(YEAR FROM d)::INTEGER,
    EXTRACT(MONTH FROM d)::SMALLINT,
    EXTRACT(DAY FROM d)::SMALLINT,
    EXTRACT(WEEK FROM d)::SMALLINT,
    EXTRACT(ISODOW FROM d)::SMALLINT,
    EXTRACT(ISODOW FROM d) IN (6, 7)
FROM generate_series('2020-01-01'::date, '2035-12-31'::date, '1 day'::interval) d
ON CONFLICT (date_actual) DO NOTHING;

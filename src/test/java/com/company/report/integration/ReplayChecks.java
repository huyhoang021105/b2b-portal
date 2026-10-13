package com.company.report.integration;

import com.company.report.shared.adapter.out.PostgresDatasetVersionReader;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Shared checks of the J1 "three executions" replay tests (plan-w4 T1). Each test compares its own business
 * columns; these checks prove the job really ran three times for the day, that the day's rows carry the run ID
 * of the last run, and that each run committed one dataset revision. Execution metadata (run IDs, timestamps)
 * is allowed to change between runs.
 */
final class ReplayChecks {

    /** Total executions of one day: the build in @BeforeAll plus two replays. */
    static final int EXECUTIONS = 3;
    static final int REPLAYS = EXECUTIONS - 1;

    private ReplayChecks() {
    }

    /** {@code table} is a constant of the calling test (rpt.* with a snapshot_date column), never user input. */
    static void assertRanThreeTimesWithLatestLineage(JdbcTemplate jdbc, String jobName, String table, LocalDate day) {
        assertEquals(EXECUTIONS, jdbc.queryForObject("""
                SELECT count(*) FROM ops.job_run_log
                WHERE job_name = ? AND target_date = ? AND status = 'SUCCESS'
                """, Integer.class, jobName, day), jobName + " SUCCESS runs for " + day);
        UUID latestRun = jdbc.queryForObject("""
                SELECT run_id FROM ops.job_run_log
                WHERE job_name = ? AND target_date = ? AND status = 'SUCCESS'
                ORDER BY started_at DESC LIMIT 1
                """, UUID.class, jobName, day);
        List<UUID> lineage = jdbc.queryForList(
                "SELECT DISTINCT job_run_id FROM " + table + " WHERE snapshot_date = ?", UUID.class, day);
        assertEquals(List.of(latestRun), lineage, table + " rows of " + day + " carry the last run ID");
        assertEquals(EXECUTIONS, new PostgresDatasetVersionReader(jdbc).current(jobName, day, day).revision(),
                jobName + " committed revision of " + day);
    }

    static int ingestEventCount(JdbcTemplate jdbc) {
        Integer n = jdbc.queryForObject("SELECT count(*) FROM ops.ingest_event", Integer.class);
        return n == null ? 0 : n;
    }
}

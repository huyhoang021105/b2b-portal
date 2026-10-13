package com.company.report.integration;

import com.company.report.shared.adapter.out.PostgresDatasetVersionReader;
import com.company.report.shared.adapter.out.PostgresJobRunRecorder;
import com.company.report.shared.application.DatasetVersion;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.time.LocalDate;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

/** Dataset version on a real ops.job_run_log. Job names are invented per test so rows never cross tests. */
@Testcontainers
class DatasetVersionIntegrationTest {

    private static final LocalDate D1 = LocalDate.of(2026, 9, 10);
    private static final LocalDate D2 = LocalDate.of(2026, 9, 11);

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:15-alpine")
            .withDatabaseName("b2b_portal").withUsername("b2b_portal").withPassword("postgres")
            .withNetworkMode(System.getenv().getOrDefault("W4_TEST_NETWORK", "bridge"));

    private static JdbcTemplate jdbc;
    private static PostgresJobRunRecorder recorder;
    private static PostgresDatasetVersionReader versions;

    @BeforeAll
    static void migrate() {
        jdbc = MockFleetEvents.migrate(POSTGRES);
        recorder = new PostgresJobRunRecorder(jdbc);
        versions = new PostgresDatasetVersionReader(jdbc);
    }

    @Test
    @DisplayName("a range never built has the empty version, and reading it twice gives the same version")
    void emptyIsStable() {
        assertEquals(DatasetVersion.EMPTY, versions.current("never_built", D1, D2));
        assertEquals(versions.current("never_built", D1, D2), versions.current("never_built", D1, D2));
    }

    @Test
    @DisplayName("start, SUCCESS and a later rebuild of a day each give a new version")
    void everyRunStepMovesTheVersion() {
        DatasetVersion before = versions.current("rebuilt_job", D1, D1);

        UUID first = recorder.start("rebuilt_job", D1);
        DatasetVersion running = versions.current("rebuilt_job", D1, D1);
        recorder.succeed(first, 5);
        DatasetVersion built = versions.current("rebuilt_job", D1, D1);
        recorder.succeed(recorder.start("rebuilt_job", D1), 5);
        DatasetVersion rebuilt = versions.current("rebuilt_job", D1, D1);

        assertNotEquals(before, running);
        assertNotEquals(running, built, "RUNNING -> SUCCESS must move it: rows read while RUNNING may be old");
        assertNotEquals(built, rebuilt);
    }

    @Test
    @DisplayName("a FAILED run moves the version too, so a half-written day is never served from cache")
    void failedRunMovesTheVersion() {
        recorder.succeed(recorder.start("failing_job", D1), 1);
        DatasetVersion built = versions.current("failing_job", D1, D1);

        recorder.fail(recorder.start("failing_job", D1), "boom");

        assertNotEquals(built, versions.current("failing_job", D1, D1));
    }

    @Test
    @DisplayName("a J2-style backfill that rewrites the log row in SQL moves the version")
    void directLogUpdateMovesTheVersion() {
        UUID run = recorder.start("backfilled_job", D1);
        recorder.succeed(run, 1);
        DatasetVersion built = versions.current("backfilled_job", D1, D1);

        jdbc.update("UPDATE ops.job_run_log SET status='RUNNING', finished_at=NULL WHERE run_id=?", run);
        DatasetVersion reopened = versions.current("backfilled_job", D1, D1);
        jdbc.update("UPDATE ops.job_run_log SET status='SUCCESS', finished_at=clock_timestamp() WHERE run_id=?", run);

        assertNotEquals(built, reopened);
        assertNotEquals(reopened, versions.current("backfilled_job", D1, D1));
    }

    @Test
    @DisplayName("runs of another job or of a day outside the range leave the version alone")
    void unrelatedRunsDoNotMoveIt() {
        recorder.succeed(recorder.start("ranged_job", D1), 1);
        DatasetVersion d1Only = versions.current("ranged_job", D1, D1);
        DatasetVersion range = versions.current("ranged_job", D1, D2);

        recorder.succeed(recorder.start("other_job", D1), 1);
        recorder.succeed(recorder.start("ranged_job", D2), 1);

        assertEquals(d1Only, versions.current("ranged_job", D1, D1));
        assertNotEquals(range, versions.current("ranged_job", D1, D2), "D2 is inside [D1, D2]");
    }
}

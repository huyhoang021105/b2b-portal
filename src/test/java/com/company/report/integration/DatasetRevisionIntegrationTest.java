package com.company.report.integration;

import com.company.report.shared.adapter.out.PostgresDatasetRevisionWriter;
import com.company.report.shared.adapter.out.PostgresDatasetVersionReader;
import com.company.report.shared.adapter.out.PostgresJobRunRecorder;
import com.company.report.shared.application.DatasetVersion;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.time.LocalDate;
import java.util.Objects;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Committed dataset revision (ops.dataset_revision). Dataset names are invented per test so rows never cross. */
@Testcontainers
class DatasetRevisionIntegrationTest {

    private static final LocalDate D1 = LocalDate.of(2026, 9, 10);
    private static final LocalDate D2 = LocalDate.of(2026, 9, 11);

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:15-alpine")
            .withDatabaseName("b2b_portal").withUsername("b2b_portal").withPassword("postgres")
            .withNetworkMode(System.getenv().getOrDefault("W4_TEST_NETWORK", "bridge"));

    private static JdbcTemplate jdbc;
    private static TransactionTemplate tx;
    private static PostgresDatasetRevisionWriter revisions;
    private static PostgresDatasetVersionReader versions;

    @BeforeAll
    static void migrate() {
        jdbc = MockFleetEvents.migrate(POSTGRES);
        tx = new TransactionTemplate(new DataSourceTransactionManager(Objects.requireNonNull(jdbc.getDataSource())));
        revisions = new PostgresDatasetRevisionWriter(jdbc);
        versions = new PostgresDatasetVersionReader(jdbc);
    }

    @Test
    @DisplayName("a day never written has revision 0 and no committed_at")
    void neverWritten() {
        DatasetVersion version = versions.current("never_written", D1, D2);

        assertEquals(0, version.revision());
        assertNull(version.committedAt());
    }

    @Test
    @DisplayName("each committed write adds one revision and moves committed_at forward")
    void committedWritesCount() {
        tx.executeWithoutResult(s -> revisions.bump("counted", D1));
        DatasetVersion first = versions.current("counted", D1, D1);
        tx.executeWithoutResult(s -> revisions.bump("counted", D1));
        DatasetVersion second = versions.current("counted", D1, D1);

        assertEquals(1, first.revision());
        assertEquals(2, second.revision());
        assertNotNull(first.committedAt());
        assertTrue(second.committedAt().isAfter(first.committedAt()));
    }

    @Test
    @DisplayName("a rolled back write leaves no revision: the data it wrote was never visible")
    void rollbackLeavesNothing() {
        tx.executeWithoutResult(s -> {
            revisions.bump("rolled_back", D1);
            s.setRollbackOnly();
        });

        assertEquals(0, versions.current("rolled_back", D1, D1).revision());
    }

    @Test
    @DisplayName("a writer joining an outer transaction (backfill) is undone with it: no revision without the data")
    void outerRollbackUndoesTheBump() {
        tx.executeWithoutResult(outer -> {
            tx.executeWithoutResult(writer -> revisions.bump("backfilled", D1));
            assertEquals(1, versions.current("backfilled", D1, D1).revision(), "seen inside the transaction");
            outer.setRollbackOnly();
        });

        assertEquals(0, versions.current("backfilled", D1, D1).revision());
    }

    @Test
    @DisplayName("bump outside a transaction is refused: it must commit together with the data")
    void needsTransaction() {
        assertThrows(IllegalStateException.class, () -> revisions.bump("no_tx", D1));
        assertEquals(0, versions.current("no_tx", D1, D1).revision());
    }

    @Test
    @DisplayName("a range sums its days; other days and other datasets do not count")
    void rangeSumsDays() {
        tx.executeWithoutResult(s -> {
            revisions.bump("ranged", D1);
            revisions.bump("ranged", D2);
            revisions.bump("ranged", D2.plusDays(1));
            revisions.bump("other_dataset", D1);
        });

        assertEquals(1, versions.current("ranged", D1, D1).revision());
        assertEquals(2, versions.current("ranged", D1, D2).revision());
    }

    @Test
    @DisplayName("job lifecycle without a write (RUNNING, FAILED) changes the token but not the revision")
    void lifecycleIsNotARevision() {
        PostgresJobRunRecorder recorder = new PostgresJobRunRecorder(jdbc);
        tx.executeWithoutResult(s -> revisions.bump("failing_job", D1));
        DatasetVersion built = versions.current("failing_job", D1, D1);

        recorder.fail(recorder.start("failing_job", D1), "boom");
        DatasetVersion failed = versions.current("failing_job", D1, D1);

        assertEquals(built.revision(), failed.revision());
        assertEquals(built.committedAt(), failed.committedAt());
        assertNotEquals(built.token(), failed.token(), "lifecycle token still moves for cursors and cache");
    }
}

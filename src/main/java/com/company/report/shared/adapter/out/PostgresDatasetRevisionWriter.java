package com.company.report.shared.adapter.out;

import com.company.report.shared.application.port.DatasetRevisionWriter;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.LocalDate;
import java.util.Objects;

/**
 * {@link DatasetRevisionWriter} on ops.dataset_revision. JdbcTemplate joins the writer's transaction; the upsert
 * locks the (dataset, day) row, so concurrent writers of the same day serialize and get distinct revisions.
 */
public class PostgresDatasetRevisionWriter implements DatasetRevisionWriter {

    private static final String BUMP_SQL = """
            INSERT INTO ops.dataset_revision(dataset, target_date, revision, committed_at)
            VALUES (?, ?, 1, clock_timestamp())
            ON CONFLICT (dataset, target_date)
            DO UPDATE SET revision = ops.dataset_revision.revision + 1, committed_at = clock_timestamp()
            """;

    private final JdbcTemplate jdbc;

    public PostgresDatasetRevisionWriter(JdbcTemplate jdbc) {
        this.jdbc = Objects.requireNonNull(jdbc, "jdbc must not be null");
    }

    @Override
    public void bump(String dataset, LocalDate day) {
        Objects.requireNonNull(dataset, "dataset must not be null");
        Objects.requireNonNull(day, "day must not be null");
        if (!TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalStateException("dataset revision must be written in the data's transaction");
        }
        jdbc.update(BUMP_SQL, dataset, day);
    }
}

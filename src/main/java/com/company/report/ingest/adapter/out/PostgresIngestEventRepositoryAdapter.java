package com.company.report.ingest.adapter.out;

import com.company.report.ingest.application.port.IngestEventRepositoryPort;
import com.company.report.ingest.domain.IngestEvent;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import java.util.function.Consumer;

import java.sql.Timestamp;
import java.util.Objects;

public class PostgresIngestEventRepositoryAdapter implements IngestEventRepositoryPort {

    private static final String SQL_INSERT_EVENT = """
            INSERT INTO ops.ingest_event (event_id, occurred_at, event_type, tenant_path, payload)
            VALUES (?, ?, ?, CAST(? AS ltree), CAST(? AS jsonb))
            ON CONFLICT (event_id) DO NOTHING
            """;

    private final JdbcTemplate jdbcTemplate;
    private final Consumer<IngestEvent> consumer;
    private final TransactionTemplate transaction;

    public PostgresIngestEventRepositoryAdapter(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = Objects.requireNonNull(jdbcTemplate, "jdbcTemplate must not be null");
        this.consumer = event -> {};
        this.transaction = null;
    }
    public PostgresIngestEventRepositoryAdapter(JdbcTemplate jdbc, Consumer<IngestEvent> consumer) {
        this.jdbcTemplate = Objects.requireNonNull(jdbc);
        this.consumer = Objects.requireNonNull(consumer);
        this.transaction = new TransactionTemplate(new DataSourceTransactionManager(jdbc.getDataSource()));
    }

    @Override
    @Transactional
    public boolean save(IngestEvent event) {
        if (transaction != null) return Boolean.TRUE.equals(transaction.execute(status -> store(event)));
        return store(event);
    }
    private boolean store(IngestEvent event) {
        int rowsAffected = jdbcTemplate.update(
                SQL_INSERT_EVENT,
                event.eventId(),
                Timestamp.from(event.occurredAt()),
                event.eventType().getCode(),
                event.tenantPath(),
                event.payloadJson()
        );
        if (rowsAffected > 0) consumer.accept(event);
        return rowsAffected > 0;
    }
}

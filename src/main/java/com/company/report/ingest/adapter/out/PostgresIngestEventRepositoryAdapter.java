package com.company.report.ingest.adapter.out;

import com.company.report.ingest.application.port.IngestEventRepositoryPort;
import com.company.report.ingest.domain.IngestEvent;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.TransactionDefinition;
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
        this.transaction = new TransactionTemplate(new DataSourceTransactionManager(jdbcTemplate.getDataSource()));
        this.transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }
    public PostgresIngestEventRepositoryAdapter(JdbcTemplate jdbc, Consumer<IngestEvent> consumer) {
        this.jdbcTemplate = Objects.requireNonNull(jdbc);
        this.consumer = Objects.requireNonNull(consumer);
        this.transaction = new TransactionTemplate(new DataSourceTransactionManager(jdbc.getDataSource()));
        this.transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    @Override
    public boolean save(IngestEvent event) {
        boolean inserted = Boolean.TRUE.equals(transaction.execute(status -> store(event)));
        // Read the committed canonical event: a duplicate request must not change its payload or tenant.
        IngestEvent stored = jdbcTemplate.queryForObject("""
                SELECT occurred_at, event_type, tenant_path::text, payload::text
                FROM ops.ingest_event WHERE event_id = ?
                """, (row, index) -> new IngestEvent(event.eventId(), row.getTimestamp("occurred_at").toInstant(),
                    com.company.report.ingest.domain.EventType.fromCode(row.getString("event_type")),
                    row.getString("tenant_path"), row.getString("payload")), event.eventId());
        consumer.accept(stored);
        return inserted;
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
        return rowsAffected > 0;
    }
}

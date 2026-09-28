package com.company.report.ingest.adapter.out;

import com.company.report.ingest.application.port.IngestEventRepositoryPort;
import com.company.report.ingest.domain.IngestEvent;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.util.Objects;

public class PostgresIngestEventRepositoryAdapter implements IngestEventRepositoryPort {

    private static final String SQL_INSERT_EVENT = """
            INSERT INTO ops.ingest_event (event_id, occurred_at, event_type, tenant_path, payload)
            VALUES (?, ?, ?, CAST(? AS ltree), CAST(? AS jsonb))
            ON CONFLICT (event_id) DO NOTHING
            """;

    private final JdbcTemplate jdbcTemplate;

    public PostgresIngestEventRepositoryAdapter(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = Objects.requireNonNull(jdbcTemplate, "jdbcTemplate must not be null");
    }

    @Override
    @Transactional
    public boolean save(IngestEvent event) {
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

package com.company.report.integration;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.flywaydb.core.Flyway;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.containers.PostgreSQLContainer;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

/**
 * Shared setup of the fleet golden tests: migrate a fresh Postgres and load the mock
 * vehicle.state.changed stream (src/test/resources/fleet/events-seed42.jsonl) into ops.ingest_event.
 * Regenerate the fixture with:
 * python3 client-generator/fleet_generator.py --events-out src/test/resources/fleet/events-seed42.jsonl
 */
final class MockFleetEvents {

    static final ObjectMapper JSON = new ObjectMapper();

    private MockFleetEvents() {
    }

    /** Runs every Flyway migration and returns a JdbcTemplate on the container. */
    static JdbcTemplate migrate(PostgreSQLContainer<?> postgres) {
        Flyway.configure()
                .dataSource(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword())
                .load().migrate();
        return new JdbcTemplate(new DriverManagerDataSource(
                postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword()));
    }

    /** Loads the whole fixture; re-sent duplicates are skipped like the ingest endpoint does. */
    static void loadEvents(JdbcTemplate jdbc) throws IOException {
        try (var in = MockFleetEvents.class.getResourceAsStream("/fleet/events-seed42.jsonl");
             var reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            for (String line; (line = reader.readLine()) != null; ) {
                insertEvent(jdbc, JSON.readTree(line));
            }
        }
    }

    static void insertEvent(JdbcTemplate jdbc, JsonNode e) {
        jdbc.update("""
                INSERT INTO ops.ingest_event (event_id, occurred_at, event_type, tenant_path, payload)
                VALUES (CAST(? AS uuid), CAST(? AS timestamptz), ?, CAST(? AS ltree), CAST(? AS jsonb))
                ON CONFLICT (event_id) DO NOTHING
                """, e.get("event_id").asText(), e.get("occurred_at").asText(), e.get("event_type").asText(),
                e.get("tenant_path").asText(), e.get("payload").toString());
    }
}

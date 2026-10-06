package com.company.report.integration;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * The mock reference seed (decision 008 D2) loads into the real schema, with its triggers and
 * constraints, and is exactly what identity_generator.py wrote next to its ground truth.
 */
@Testcontainers
class ReferenceSeedIntegrationTest {

    private static final Path GENERATED_SEED = Path.of("client-generator/seed_reference.sql");
    private static final Path SEED_MIGRATION =
            Path.of("src/main/resources/db/migration/V15__seed_reference_identity_drivers.sql");
    private static final File GROUND_TRUTH = new File("client-generator/ground_truth_identity.json");

    // metadata.rows key in ground_truth_identity.json -> query counting the seeded rows
    private static final Map<String, String> COUNT_QUERIES = new LinkedHashMap<>();

    static {
        COUNT_QUERIES.put("organization", "SELECT count(*) FROM identity.organization WHERE id IN (11, 12, 13)");
        COUNT_QUERIES.put("app_role", "SELECT count(*) FROM authz.app_role");
        COUNT_QUERIES.put("user_account", "SELECT count(*) FROM identity.user_account");
        COUNT_QUERIES.put("user_membership", "SELECT count(*) FROM identity.user_membership");
        COUNT_QUERIES.put("user_role_assignment", "SELECT count(*) FROM authz.user_role_assignment");
        COUNT_QUERIES.put("driver", "SELECT count(*) FROM biz.driver WHERE id BETWEEN 5001 AND 5400");
        COUNT_QUERIES.put("audit_log", "SELECT count(*) FROM ops.audit_log");
    }

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:15-alpine")
            .withDatabaseName("b2b_portal").withUsername("b2b_portal").withPassword("postgres")
            .withNetworkMode(System.getenv().getOrDefault("W4_TEST_NETWORK", "bridge"));

    private static JdbcTemplate jdbc;

    @BeforeAll
    static void migrate() {
        Flyway.configure()
                .dataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword())
                .load().migrate();
        jdbc = new JdbcTemplate(new DriverManagerDataSource(
                POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword()));
    }

    @Test
    @DisplayName("V15 is a byte-for-byte copy of the generator's seed_reference.sql")
    void migrationIsTheGeneratedSeed() throws Exception {
        assertEquals(-1L, Files.mismatch(GENERATED_SEED, SEED_MIGRATION),
                "regenerate, then cp client-generator/seed_reference.sql to V15 (only before V15 is merged)");
    }

    @Test
    @DisplayName("every seeded table has the row count recorded in ground_truth_identity.json")
    void rowCountsMatchGroundTruthMetadata() throws Exception {
        JsonNode rows = new ObjectMapper().readTree(GROUND_TRUTH).get("metadata").get("rows");

        for (Map.Entry<String, String> table : COUNT_QUERIES.entrySet()) {
            assertEquals(rows.get(table.getKey()).asLong(), jdbc.queryForObject(table.getValue(), Long.class),
                    table.getKey());
        }
    }

    @Test
    @DisplayName("running the seed a second time changes nothing (ON CONFLICT DO NOTHING)")
    void seedIsIdempotent() throws Exception {
        Map<String, Long> before = currentCounts();

        jdbc.execute(Files.readString(SEED_MIGRATION));

        assertEquals(before, currentCounts());
    }

    @Test
    @DisplayName("organizations 11/12 exist before the reporting window starts on 2026-08-24")
    void v13OrganizationsPredateWindow() {
        assertEquals(0, jdbc.queryForObject("""
                SELECT count(*) FROM identity.organization
                WHERE id IN (11, 12) AND created_at >= TIMESTAMPTZ '2026-08-24 00:00:00+07'
                """, Integer.class));
    }

    @Test
    @DisplayName("user_account.first_login_at is the first successful LOGIN in ops.audit_log")
    void firstLoginMatchesAuditLog() {
        assertEquals(0, jdbc.queryForObject("""
                SELECT count(*) FROM identity.user_account u
                LEFT JOIN (SELECT actor_user_id, min(created_at) AS first_login
                           FROM ops.audit_log WHERE action = 'LOGIN' GROUP BY actor_user_id) a
                       ON a.actor_user_id = u.id
                WHERE u.first_login_at IS DISTINCT FROM a.first_login
                """, Integer.class));
    }

    private static Map<String, Long> currentCounts() {
        Map<String, Long> counts = new LinkedHashMap<>();
        COUNT_QUERIES.forEach((table, sql) -> counts.put(table, jdbc.queryForObject(sql, Long.class)));
        return counts;
    }
}

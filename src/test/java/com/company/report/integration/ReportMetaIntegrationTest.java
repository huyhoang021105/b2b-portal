package com.company.report.integration;

import com.company.report.shared.adapter.out.PostgresReportMetaReader;
import com.company.report.shared.application.ReportMeta;
import com.company.report.shared.application.ReportMetaService;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** meta.data_as_of / revision from a real ops.job_run_log. */
@Testcontainers
class ReportMetaIntegrationTest {

    private static final Instant NOW = Instant.parse("2026-10-08T03:00:00Z");
    private static final LocalDate DAY = LocalDate.of(2026, 9, 22);

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:15-alpine")
            .withDatabaseName("b2b_portal").withUsername("b2b_portal").withPassword("postgres")
            .withNetworkMode(System.getenv().getOrDefault("W4_TEST_NETWORK", "bridge"));

    private static JdbcTemplate jdbc;
    private static ReportMetaService meta;

    @BeforeAll
    static void seed() {
        jdbc = MockFleetEvents.migrate(POSTGRES);
        meta = new ReportMetaService(new PostgresReportMetaReader(jdbc), Clock.fixed(NOW, ZoneOffset.UTC));
        run("fleet_daily_rollup", DAY, "SUCCESS", "2026-09-23T02:05:00Z");
        run("fleet_daily_rollup", DAY, "FAILED", "2026-10-01T02:05:00Z");
        run("fleet_daily_rollup", DAY, "SUCCESS", "2026-10-02T09:00:00Z");   // a replay
    }

    @Test
    @DisplayName("data_as_of is the latest successful build of the day; revision counts successful builds only")
    void builtTwice() {
        assertEquals(new ReportMeta(Instant.parse("2026-10-02T09:00:00Z"), NOW, 2), meta.meta("fleet_daily_rollup", DAY));
    }

    @Test
    @DisplayName("a day never built: data_as_of null, revision 0 (not an error)")
    void neverBuilt() {
        assertEquals(new ReportMeta(null, NOW, 0), meta.meta("fleet_daily_rollup", DAY.plusDays(1)));
    }

    private static void run(String job, LocalDate day, String status, String finishedAt) {
        Instant finished = Instant.parse(finishedAt);
        jdbc.update("""
                INSERT INTO ops.job_run_log (job_name, target_date, status, started_at, finished_at)
                VALUES (?, ?, ?, ?, ?)
                """, job, day, status, Timestamp.from(finished.minusSeconds(60)), Timestamp.from(finished));
    }
}

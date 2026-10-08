package com.company.report.integration;

import com.company.report.alerting.adapter.in.FreshnessController;
import com.company.report.alerting.adapter.out.PostgresJobRunLogReader;
import com.company.report.alerting.application.usecase.FreshnessService;
import com.company.report.alerting.domain.FreshnessPolicy;
import com.company.report.alerting.domain.JobRunSummary;
import com.fasterxml.jackson.databind.SerializationFeature;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Freshness on a real ops.job_run_log, at a fixed clock of 09/10 05:00 +07 (data of 08/10 due since 04:00).
 * Job names are invented per scenario so the rows of one test never count for another.
 */
@Testcontainers
class FreshnessIntegrationTest {

    private static final ZoneId HCM = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final ZonedDateTime NOW = ZonedDateTime.of(2026, 10, 9, 5, 0, 0, 0, HCM);
    private static final LocalDate D1 = LocalDate.of(2026, 10, 8);
    private static final LocalDate D2 = LocalDate.of(2026, 10, 7);
    private static final FreshnessPolicy POLICY =
            new FreshnessPolicy(HCM, LocalTime.of(2, 0), Duration.ofMinutes(30), Duration.ofHours(2));

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:15-alpine")
            .withDatabaseName("b2b_portal").withUsername("b2b_portal").withPassword("postgres")
            .withNetworkMode(System.getenv().getOrDefault("W4_TEST_NETWORK", "bridge"));

    private static JdbcTemplate jdbc;
    private static PostgresJobRunLogReader reader;

    @BeforeAll
    static void seedJobLog() {
        jdbc = MockFleetEvents.migrate(POSTGRES);
        reader = new PostgresJobRunLogReader(jdbc);
        run("fresh_job", D2, "SUCCESS", 0);
        run("fresh_job", D1, "SUCCESS", 1);
        run("late_job", D2, "SUCCESS", 0);
        run("late_job", D1, "RUNNING", 1);
        run("failing_job", D2, "SUCCESS", 0);
        run("failing_job", D1, "FAILED", 1);
        run("failing_job", D1, "FAILED", 2);
        run("recovered_job", D1, "FAILED", 0);
        run("recovered_job", D1, "FAILED", 1);
        run("recovered_job", D1, "SUCCESS", 2);
    }

    @Test
    @DisplayName("reader: last success, last run and failures counted only since the last success")
    void readerSummaries() {
        assertEquals(new JobRunSummary("failing_job", D2, finishedAt(D2, 0), D1, 2), reader.summary("failing_job"));
        assertEquals(0, reader.summary("recovered_job").consecutiveFailures(), "a success resets the count");
        assertEquals(new JobRunSummary("never_ran", null, null, null, 0), reader.summary("never_ran"));
    }

    @Test
    @DisplayName("GET /_meta/freshness: OK, LATE, FAILING and NOT_RUN from the same log")
    void endpointReportsEachStatus() throws Exception {
        FreshnessService service = new FreshnessService(reader, POLICY,
                List.of("fresh_job", "late_job", "failing_job", "never_ran"), Clock.fixed(NOW.toInstant(), HCM));
        // Same date format as the app: Spring Boot turns WRITE_DATES_AS_TIMESTAMPS off, plain standalone does not.
        MockMvc mvc = MockMvcBuilders.standaloneSetup(new FreshnessController(service))
                .setMessageConverters(new MappingJackson2HttpMessageConverter(Jackson2ObjectMapperBuilder.json()
                        .featuresToDisable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS).build()))
                .build();

        mvc.perform(get("/_meta/freshness"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sla").value("PT2H"))
                .andExpect(jsonPath("$.jobs[0].status").value("OK"))
                .andExpect(jsonPath("$.jobs[0].data_age_hours").value(5))
                .andExpect(jsonPath("$.jobs[1].status").value("LATE"))
                .andExpect(jsonPath("$.jobs[1].expected_date").value("2026-10-08"))
                .andExpect(jsonPath("$.jobs[2].status").value("FAILING"))
                .andExpect(jsonPath("$.jobs[2].consecutive_failures").value(2))
                .andExpect(jsonPath("$.jobs[3].status").value("NOT_RUN"));
    }

    /** A run for {@code day}, started at 02:00 of the next day plus {@code minutes}, finished 5 minutes later. */
    private static void run(String job, LocalDate day, String status, int minutes) {
        jdbc.update("""
                INSERT INTO ops.job_run_log (job_name, target_date, status, started_at, finished_at)
                VALUES (?, ?, ?, ?, ?)
                """, job, day, status, Timestamp.from(startedAt(day, minutes)),
                "RUNNING".equals(status) ? null : Timestamp.from(finishedAt(day, minutes)));
    }

    private static Instant startedAt(LocalDate day, int minutes) {
        return day.plusDays(1).atTime(2, minutes).atZone(HCM).toInstant();
    }

    private static Instant finishedAt(LocalDate day, int minutes) {
        return startedAt(day, minutes).plusSeconds(300);
    }
}

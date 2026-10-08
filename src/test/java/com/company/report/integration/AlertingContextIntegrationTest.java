package com.company.report.integration;

import com.company.report.App;
import com.company.report.alerting.adapter.in.AlertScheduler;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * The whole application with the alert loop enabled, on an empty migrated database: the beans wire (no second
 * LockProvider bean clashing with the jobs one), and evaluation ticks fire exactly what an empty system
 * deserves, "the pipeline did not run" (F3) for the root job, and nothing else.
 */
@SpringBootTest(classes = App.class, properties = {
        "alerts.evaluation.enabled=true",
        "alerts.evaluation.initial-delay=PT1H"   // the test calls the tick itself
})
@Testcontainers
class AlertingContextIntegrationTest {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:15-alpine")
            .withDatabaseName("b2b_portal").withUsername("b2b_portal").withPassword("postgres")
            .withNetworkMode(System.getenv().getOrDefault("W4_TEST_NETWORK", "bridge"));

    @Autowired
    private AlertScheduler scheduler;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    @DisplayName("ticks on an empty system open one alert, F3 for report_write_pipeline, and nothing else")
    void ticksOnEmptySystem() {
        scheduler.evaluate();
        scheduler.evaluate();   // a second tick keeps the same alert open, it does not add one

        assertEquals(List.of("F3_JOB_NOT_RUN report_write_pipeline OPEN"), jdbc.queryForList(
                "SELECT rule_id || ' ' || scope_key || ' ' || status FROM ops.alert", String.class));
    }
}

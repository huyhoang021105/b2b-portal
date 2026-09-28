package com.company.report.integration;

import com.company.report.App;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Fast full-context smoke test — no external Postgres needed, since the
 * liveness/readiness probes are process-state indicators, not DB-backed.
 * See {@link ApplicationContextIT} for the Testcontainers-backed variant
 * that also asserts the DB-aggregated /actuator/health.
 */
@SpringBootTest(
        classes = App.class,
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
                "spring.autoconfigure.exclude=org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration,org.springframework.boot.autoconfigure.data.jdbc.JdbcRepositoriesAutoConfiguration",
                // No DataSource here, so the readiness group's "db" member does not exist.
                "management.endpoint.health.validate-group-membership=false"
        }
)
class ReportApplicationTests {

    @Autowired
    private TestRestTemplate restTemplate;

    @Test
    @DisplayName("Spring context loads")
    void contextLoads() {
    }

    @Test
    @DisplayName("GET /actuator/health/liveness reports UP")
    void livenessProbeReportsUp() {
        assertUp("/actuator/health/liveness");
    }

    @Test
    @DisplayName("GET /actuator/health/readiness reports UP")
    void readinessProbeReportsUp() {
        assertUp("/actuator/health/readiness");
    }

    @Test
    @DisplayName("GET /health/live and /health/ready report UP")
    void shortProbePathsReportUp() {
        assertUp("/health/live");
        assertUp("/health/ready");
    }

    private void assertUp(String path) {
        ResponseEntity<String> response = restTemplate.getForEntity(path, String.class);

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertTrue(response.getBody() != null && response.getBody().contains("\"status\":\"UP\""));
    }
}

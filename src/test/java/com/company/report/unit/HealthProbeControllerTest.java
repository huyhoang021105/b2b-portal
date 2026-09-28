package com.company.report.unit;

import com.company.report.shared.adapter.in.HealthProbeController;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.actuate.health.Health;
import org.springframework.boot.actuate.health.HealthEndpoint;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class HealthProbeControllerTest {

    private final HealthEndpoint healthEndpoint = mock(HealthEndpoint.class);
    private final HealthProbeController controller = new HealthProbeController(healthEndpoint);

    @Test
    @DisplayName("/health/ready → 200 when the readiness group is UP")
    void readyWhenUp() {
        when(healthEndpoint.healthForPath("readiness")).thenReturn(Health.up().build());

        ResponseEntity<Map<String, String>> response = controller.ready();

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertEquals("UP", response.getBody().get("status"));
    }

    @Test
    @DisplayName("/health/ready → 503 when the DB makes readiness DOWN")
    void notReadyWhenDown() {
        when(healthEndpoint.healthForPath("readiness")).thenReturn(Health.down().build());

        ResponseEntity<Map<String, String>> response = controller.ready();

        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, response.getStatusCode());
        assertEquals("DOWN", response.getBody().get("status"));
    }

    @Test
    @DisplayName("/health/live reads the liveness group, not readiness")
    void liveUsesLivenessGroup() {
        when(healthEndpoint.healthForPath("liveness")).thenReturn(Health.up().build());
        when(healthEndpoint.healthForPath("readiness")).thenReturn(Health.down().build());

        assertEquals(HttpStatus.OK, controller.live().getStatusCode());
    }
}

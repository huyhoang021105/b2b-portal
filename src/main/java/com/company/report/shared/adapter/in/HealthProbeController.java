package com.company.report.shared.adapter.in;

import org.springframework.boot.actuate.health.HealthComponent;
import org.springframework.boot.actuate.health.HealthEndpoint;
import org.springframework.boot.actuate.health.Status;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * Short probe paths used by compose/orchestrators, backed by the actuator health groups:
 * <ul>
 *   <li>{@code /health/live}: the process is alive (restart it if not). No DB check.</li>
 *   <li>{@code /health/ready}: it can serve reports now, i.e. the DB answers
 *       (stop sending traffic if not). Groups are configured in application.yml.</li>
 * </ul>
 * Answers 200 when UP, 503 otherwise, so a plain HTTP check is enough.
 */
@RestController
public class HealthProbeController {

    private final HealthEndpoint healthEndpoint;

    public HealthProbeController(HealthEndpoint healthEndpoint) {
        this.healthEndpoint = healthEndpoint;
    }

    @GetMapping(value = "/health/live", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<Map<String, String>> live() {
        return probe("liveness");
    }

    @GetMapping(value = "/health/ready", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<Map<String, String>> ready() {
        return probe("readiness");
    }

    private ResponseEntity<Map<String, String>> probe(String group) {
        HealthComponent health = healthEndpoint.healthForPath(group);
        Status status = health != null ? health.getStatus() : Status.UNKNOWN;
        HttpStatus httpStatus = Status.UP.equals(status) ? HttpStatus.OK : HttpStatus.SERVICE_UNAVAILABLE;
        return ResponseEntity.status(httpStatus).body(Map.of("status", status.getCode()));
    }
}

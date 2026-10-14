package com.company.report.integration;

import com.company.report.App;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.test.autoconfigure.actuate.observability.AutoConfigureObservability;
import org.springframework.http.HttpStatus;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(classes=App.class,webEnvironment=SpringBootTest.WebEnvironment.RANDOM_PORT,properties={
        "spring.autoconfigure.exclude=org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration,org.springframework.boot.autoconfigure.data.jdbc.JdbcRepositoriesAutoConfiguration",
        "management.endpoint.health.validate-group-membership=false"})
@AutoConfigureObservability
class PrometheusHistogramIntegrationTest {
    @Autowired private TestRestTemplate http;
    @Test void httpObservationsPublishBucketsForAggregatableP95() {
        assertEquals(HttpStatus.OK,http.getForEntity("/health",String.class).getStatusCode());
        var scrape=http.getForEntity("/actuator/prometheus",String.class);
        assertEquals(HttpStatus.OK,scrape.getStatusCode());
        assertTrue(scrape.getBody().lines().anyMatch(line -> line.startsWith("http_server_requests_seconds_bucket{")
                && line.contains("uri=\"/health\"") && line.contains("le=\"+Inf\"")
                && Double.parseDouble(line.substring(line.lastIndexOf(' ')+1))==1.0),scrape.getBody());
    }
}

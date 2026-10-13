package com.company.report.integration;

import com.company.report.App;
import com.company.report.errorcase.domain.ActionListExportLimits;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.*;
import java.time.Duration;
import java.util.Base64;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(classes=App.class,webEnvironment=SpringBootTest.WebEnvironment.RANDOM_PORT,properties={
        "reports.api-tokens=csv:7005", "reports.action-list-export.max-rows=12",
        "reports.action-list-export.max-bytes=4096", "reports.action-list-export.timeout=PT10S",
        "reports.action-list-export.query-timeout=PT2S"})
@Testcontainers
class ActionListCsvContextIntegrationTest {
    @Container @ServiceConnection static final PostgreSQLContainer<?> DB = new PostgreSQLContainer<>("postgres:15-alpine")
            .withUsername("b2b_portal").withPassword("test")
            .withNetworkMode(System.getenv().getOrDefault("W4_TEST_NETWORK", "bridge"));
    @Autowired private TestRestTemplate http;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private ActionListExportLimits limits;
    @Autowired private ObjectMapper json;

    @BeforeEach void fixture() {
        jdbc.execute("TRUNCATE ops.error_case CASCADE");
        new ResourceDatabasePopulator(new ClassPathResource("actionlist/scoped-cases.sql")).execute(jdbc.getDataSource());
    }
    private ResponseEntity<String> export(String query) {
        var headers = new HttpHeaders(); headers.setBearerAuth("csv");
        return http.exchange("/action-list/export.csv?scope_path=vn.xanh_ha_noi" + query,HttpMethod.GET,new HttpEntity<>(headers),String.class);
    }

    @Test void realApplicationWiresAuthenticatedCsvAndManifest() throws Exception {
        var response = export("&status=RESOLVED"); assertEquals(HttpStatus.OK,response.getStatusCode());
        assertTrue(response.getHeaders().getContentType().isCompatibleWith(MediaType.parseMediaType("text/csv")));
        assertTrue(response.getBody().contains("case-e"));
        var meta = json.readTree(Base64.getUrlDecoder().decode(response.getHeaders().getFirst("X-Export-Manifest")));
        assertEquals(1,meta.get("row_count").asInt()); assertTrue(meta.get("data_as_of").isNull());
    }

    @Test void actualFilterRejectsMissingTokenAndInvalidScope() {
        assertEquals(HttpStatus.UNAUTHORIZED,http.getForEntity("/action-list/export.csv?scope_path=vn.xanh_ha_noi",String.class).getStatusCode());
        assertEquals(HttpStatus.UNPROCESSABLE_ENTITY,export("&sort=invalid").getStatusCode());
        var headers = new HttpHeaders(); headers.setBearerAuth("csv");
        assertEquals(HttpStatus.FORBIDDEN,http.exchange("/action-list/export.csv?scope_path=us.company",HttpMethod.GET,
                new HttpEntity<>(headers),String.class).getStatusCode());
    }

    @Test void configuredLimitsAreBoundAndEnforced() {
        assertEquals(12,limits.maxRows()); assertEquals(4096,limits.maxBytes());
        assertEquals(Duration.ofSeconds(10),limits.timeout()); assertEquals(Duration.ofSeconds(2),limits.queryTimeout());
        jdbc.update("""
                INSERT INTO ops.error_case(id,fingerprint,source,component,error_category,error_code,title,severity,tenant_path)
                SELECT 'ctx-'||g,md5(g::text),'TEST','context-fixture','INFRA','CASE','fixture','P1','vn.xanh_ha_noi'::ltree
                FROM generate_series(1,13) g
                """);
        var response = export("&component=context-fixture"); assertEquals(HttpStatus.UNPROCESSABLE_ENTITY,response.getStatusCode());
        assertNull(response.getHeaders().getFirst("Content-Disposition"));
    }
}

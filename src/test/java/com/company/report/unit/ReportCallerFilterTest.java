package com.company.report.unit;

import com.company.report.access.adapter.in.ReportCallerFilter;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ReportCallerFilterTest {

    private static final ObjectMapper JSON = new ObjectMapper().registerModule(new JavaTimeModule());
    private final ReportCallerFilter filter = new ReportCallerFilter("tok-a:7005, tok-b:7002", JSON);

    @Test
    @DisplayName("a known token sets the caller to its user account and lets the request through")
    void knownToken() throws Exception {
        MockFilterChain chain = new MockFilterChain();
        MockHttpServletRequest req = request("/reports/fleet-overview", "Bearer tok-b");

        filter.doFilter(req, new MockHttpServletResponse(), chain);

        assertNotNull(chain.getRequest(), "passed on");
        assertEquals(7002L, ReportCallerFilter.requireCaller(req));
    }

    @Test
    @DisplayName("all report prefixes fail closed, including resource roots and future routes")
    void unknownToken() throws Exception {
        for (String path : new String[]{"/reports", "/reports/error-cases", "/reports/telemetry-overview",
                "/action-list", "/action-list/case-id", "/telemetry", "/telemetry/daily", "/requests", "/requests/top-errors"}) {
            for (String header : new String[]{null, "Bearer nope", "tok-a"}) {
                MockFilterChain chain = new MockFilterChain();
                MockHttpServletResponse res = new MockHttpServletResponse();

                filter.doFilter(request(path, header), res, chain);

                assertEquals(401, res.getStatus(), path + ": " + header);
                assertNull(chain.getRequest());
            }
        }
    }

    @Test
    @DisplayName("health, ingest, operator routes and similar names stay outside report auth")
    void otherPathsUntouched() throws Exception {
        for (String path : new String[]{"/health/ready", "/api/v1/events", "/error-cases/case-id",
                "/internal/jobs/pipeline/backfill", "/reports-extra", "/action-list-extra"}) {
            MockFilterChain chain = new MockFilterChain();

            filter.doFilter(request(path, null), new MockHttpServletResponse(), chain);

            assertNotNull(chain.getRequest());
        }
    }

    @Test
    @DisplayName("no token configured: report requests are refused; a malformed config fails at startup")
    void configuration() throws Exception {
        MockHttpServletResponse res = new MockHttpServletResponse();
        new ReportCallerFilter("", JSON).doFilter(request("/reports/users", "Bearer "), res, new MockFilterChain());
        assertEquals(401, res.getStatus());

        assertThrows(IllegalArgumentException.class, () -> new ReportCallerFilter("no-user-id", JSON));
        assertThrows(IllegalArgumentException.class, () -> new ReportCallerFilter("t:1,t:2", JSON));
    }

    private static MockHttpServletRequest request(String path, String authorization) {
        MockHttpServletRequest req = new MockHttpServletRequest("GET", path);
        req.setServletPath(path);
        if (authorization != null) {
            req.addHeader("Authorization", authorization);
        }
        return req;
    }
}

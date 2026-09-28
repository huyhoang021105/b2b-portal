package com.company.report.unit;

import com.company.report.shared.adapter.in.web.TraceIdFilter;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

class TraceIdFilterTest {

    private final TraceIdFilter filter = new TraceIdFilter();

    @Test
    @DisplayName("no incoming id → a new one is generated, put in the MDC and the response header")
    void generatesTraceId() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicReference<String> seenInChain = new AtomicReference<>();

        filter.doFilter(new MockHttpServletRequest(), response,
                new MockFilterChain() {
                    @Override
                    public void doFilter(jakarta.servlet.ServletRequest req, jakarta.servlet.ServletResponse res) {
                        seenInChain.set(MDC.get(TraceIdFilter.MDC_KEY));
                    }
                });

        String header = response.getHeader(TraceIdFilter.HEADER);
        assertThat(header).isNotBlank();
        assertThat(seenInChain.get()).isEqualTo(header);
    }

    @Test
    @DisplayName("a well-formed incoming X-Trace-Id is reused")
    void reusesSafeIncomingId() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader(TraceIdFilter.HEADER, "client-trace-1234");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, new MockFilterChain());

        assertThat(response.getHeader(TraceIdFilter.HEADER)).isEqualTo("client-trace-1234");
    }

    @Test
    @DisplayName("an unsafe incoming X-Trace-Id is replaced, so it cannot reach the logs")
    void replacesUnsafeIncomingId() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader(TraceIdFilter.HEADER, "evil\"} {\"level\":\"ERROR");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, new MockFilterChain());

        assertThat(response.getHeader(TraceIdFilter.HEADER)).doesNotContain("evil");
    }

    @Test
    @DisplayName("the MDC is cleared after the request, so pooled threads do not leak ids")
    void clearsMdcAfterRequest() throws Exception {
        filter.doFilter(new MockHttpServletRequest(), new MockHttpServletResponse(), new MockFilterChain());

        assertThat(MDC.get(TraceIdFilter.MDC_KEY)).isNull();
    }
}

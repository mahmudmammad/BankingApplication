package az.gateway;

import io.opentelemetry.api.trace.Span;
import io.opentelemetry.api.trace.SpanContext;
import io.opentelemetry.api.trace.TraceFlags;
import io.opentelemetry.api.trace.TraceState;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.junit.jupiter.api.Assertions.*;

class RequestTraceFilterTest {
    private final RequestTraceFilter requestTraceFilter = new RequestTraceFilter();

    @Test
    void returnsActiveTraceIdInsteadOfEchoingUntrustedHeader() throws Exception {
        String traceId = "0123456789abcdef0123456789abcdef";
        var spanContext = SpanContext.create(traceId, "0123456789abcdef",
                TraceFlags.getSampled(), TraceState.getDefault());
        var request = new MockHttpServletRequest("GET", "/customers/me");
        request.addHeader("X-Trace-Id", "untrusted");
        var response = new MockHttpServletResponse();
        var filterChain = new MockFilterChain();
        try (var traceScope = Span.wrap(spanContext).makeCurrent()) {
            requestTraceFilter.doFilter(request, response, filterChain);
        }
        assertEquals(traceId, response.getHeader("X-Trace-Id"));
        assertSame(request, filterChain.getRequest());
    }

    @Test
    void forwardsRequestWithoutTraceHeaderWhenAgentIsAbsent() throws Exception {
        var request = new MockHttpServletRequest("GET", "/customers/me");
        var response = new MockHttpServletResponse();
        var filterChain = new MockFilterChain();
        requestTraceFilter.doFilter(request, response, filterChain);
        assertNull(response.getHeader("X-Trace-Id"));
        assertSame(request, filterChain.getRequest());
    }
}

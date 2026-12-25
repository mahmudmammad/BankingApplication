package az.gateway;

import io.opentelemetry.api.trace.Span;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.servlet.HandlerMapping;

import java.io.IOException;

@Component
class RequestTraceFilter extends OncePerRequestFilter {
    private static final Logger requestLogger = LoggerFactory.getLogger(RequestTraceFilter.class);

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return request.getRequestURI().startsWith("/actuator/");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        var spanContext = Span.current().getSpanContext();
        if (!spanContext.isValid()) {
            filterChain.doFilter(request, response);
            return;
        }
        String traceId = spanContext.getTraceId();
        response.setHeader("X-Trace-Id", traceId);
        filterChain.doFilter(request, response);
        Object route = request.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE);
        requestLogger.info("method={} route={} status={} traceId={}", request.getMethod(),
                route, response.getStatus(), traceId);
    }
}

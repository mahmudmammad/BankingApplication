package az.banking.audit;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.HandlerMapping;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.util.Map;
import java.util.UUID;

// Runs after the service transaction has rolled back. Never copy credentials or request bodies.
@Configuration(proxyBeanMethods = false)
@RequiredArgsConstructor
class AuditFailureInterceptor implements HandlerInterceptor, WebMvcConfigurer {
    private final AuditLog auditLog;

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(this);
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response,
                                Object handler, Exception exception) {
        if (response.getStatus() < 400 || !(handler instanceof HandlerMethod handlerMethod)) {
            return;
        }
        AuditFailure annotation = handlerMethod.getMethodAnnotation(AuditFailure.class);
        if (annotation != null) {
            auditLog.failure(annotation.value(), accountIdFromPath(request), response.getStatus());
        }
    }

    private UUID accountIdFromPath(HttpServletRequest request) {
        Object variables = request.getAttribute(HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE);
        if (variables instanceof Map<?, ?> path && path.get("accountId") instanceof String accountId) {
            try {
                return UUID.fromString(accountId);
            } catch (IllegalArgumentException invalidId) {
                return null;
            }
        }
        return null;
    }
}

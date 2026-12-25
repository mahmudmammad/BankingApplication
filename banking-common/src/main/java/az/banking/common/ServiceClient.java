package az.banking.common;

import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.client.RestClient;

public final class ServiceClient {
    private ServiceClient() {}

    public static RestClient create(RestClient.Builder restClientBuilder, String baseUrl) {
        return restClientBuilder.baseUrl(baseUrl)
                .requestInterceptor((request, body, execution) -> {
                    var authentication = SecurityContextHolder.getContext().getAuthentication();
                    if (authentication instanceof JwtAuthenticationToken bearer) {
                        request.getHeaders().setBearerAuth(bearer.getToken().getTokenValue());
                    }
                    return execution.execute(request, body);
                }).build();
    }
}

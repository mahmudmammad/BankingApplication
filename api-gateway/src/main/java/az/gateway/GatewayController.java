package az.gateway;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.net.URI;
import java.util.List;
import java.util.Map;

@RestController
class GatewayController {
    private final RestClient restClient;
    private final String authUrl;
    private final String customerUrl;
    private final String accountUrl;
    private final String transactionUrl;
    private final String auditUrl;

    GatewayController(RestClient.Builder restClientBuilder,
                      @Value("${AUTH_URL:http://127.0.0.1:8081}") String authUrl,
                      @Value("${CUSTOMER_URL:http://127.0.0.1:8082}") String customerUrl,
                      @Value("${ACCOUNT_URL:http://127.0.0.1:8083}") String accountUrl,
                      @Value("${TRANSACTION_URL:http://127.0.0.1:8084}") String transactionUrl,
                      @Value("${AUDIT_URL:http://127.0.0.1:8085}") String auditUrl) {
        this.restClient = restClientBuilder.build();
        this.authUrl = authUrl;
        this.customerUrl = customerUrl;
        this.accountUrl = accountUrl;
        this.transactionUrl = transactionUrl;
        this.auditUrl = auditUrl;
    }

    @RequestMapping({"/auth/register", "/auth/login"})
    ResponseEntity<byte[]> authentication(HttpServletRequest request, @RequestBody(required = false) byte[] body) {
        return forward(authUrl, request, body);
    }

    @RequestMapping({"/customers", "/customers/{customerId}"})
    ResponseEntity<byte[]> customers(HttpServletRequest request, @RequestBody(required = false) byte[] body) {
        return forward(customerUrl, request, body);
    }

    @RequestMapping({"/customers/{customerId}/accounts", "/accounts", "/accounts/{accountId}",
            "/accounts/{accountId}/freeze", "/accounts/{accountId}/unfreeze"})
    ResponseEntity<byte[]> accounts(HttpServletRequest request, @RequestBody(required = false) byte[] body) {
        return forward(accountUrl, request, body);
    }

    @RequestMapping({"/transfers", "/api/transactions/{operation}", "/api/accounts/{id}/transactions",
            "/accounts/{id}/transactions"})
    ResponseEntity<byte[]> transactions(HttpServletRequest request, @RequestBody(required = false) byte[] body) {
        return forward(transactionUrl, request, body);
    }

    @GetMapping("/api/audit")
    ResponseEntity<byte[]> audit(HttpServletRequest request) {
        return forward(auditUrl, request, null);
    }

    private ResponseEntity<byte[]> forward(String serviceUrl, HttpServletRequest request, byte[] body) {
        String query = request.getQueryString() == null ? "" : "?" + request.getQueryString();
        URI target = URI.create(serviceUrl + request.getRequestURI() + query);
        var outgoing = restClient.method(HttpMethod.valueOf(request.getMethod())).uri(target);
        for (String header : List.of("Authorization", "Content-Type", "Idempotency-Key")) {
            String value = request.getHeader(header);
            if (value != null) {
                outgoing.header(header, value);
            }
        }
        if (body != null) {
            outgoing.body(body);
        }
        return outgoing.exchange((sentRequest, response) -> {
            HttpHeaders headers = new HttpHeaders();
            for (String header : List.of("Content-Type", "Location", "WWW-Authenticate", "Allow", "Cache-Control")) {
                String value = response.getHeaders().getFirst(header);
                if (value != null) {
                    headers.set(header, value);
                }
            }
            return new ResponseEntity<>(response.getBody().readAllBytes(), headers, response.getStatusCode());
        });
    }

    @ExceptionHandler(RestClientException.class)
    ResponseEntity<?> unavailable() {
        return ResponseEntity.status(503).body(Map.of("status", 503, "code", "SERVICE_UNAVAILABLE",
                "message", "Service unavailable. Retry writes with the same idempotency key."));
    }
}

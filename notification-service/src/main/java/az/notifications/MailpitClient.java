package az.notifications;

import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.UUID;

@Component
class MailpitClient {
    private final RestClient restClient;

    MailpitClient(@Value("${MAILPIT_URL:http://127.0.0.1:8025}") String mailpitUrl) {
        HttpClient httpClient = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();
        var requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(Duration.ofSeconds(5));
        restClient = RestClient.builder().baseUrl(mailpitUrl).requestFactory(requestFactory).build();
    }

    boolean containsReceipt(UUID transactionId) {
        JsonNode response = restClient.get().uri("/api/v1/search?query={id}", transactionId)
                .retrieve().body(JsonNode.class);
        if (response == null || !response.path("messages").isArray()) {
            throw new RestClientException("Invalid Mailpit search response");
        }
        for (JsonNode message : response.path("messages")) {
            if (message.path("Subject").asText().endsWith(" | " + transactionId)) {
                return true;
            }
        }
        return false;
    }
}

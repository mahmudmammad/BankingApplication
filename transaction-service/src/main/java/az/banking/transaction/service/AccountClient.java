package az.banking.transaction.service;

import az.banking.common.ServiceClient;
import az.banking.transaction.dto.TransactionResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

import java.util.UUID;

@Component
class AccountClient {
    private final RestClient accountClient;

    AccountClient(RestClient.Builder restClientBuilder, @Value("${ACCOUNT_URL:http://127.0.0.1:8083}") String accountUrl) {
        accountClient = ServiceClient.create(restClientBuilder, accountUrl);
    }

    TransactionResponse post(String operation, Object request, String idempotencyKey) {
        return accountClient.post().uri("/internal/postings/{operation}", operation)
                .header("Idempotency-Key", idempotencyKey)
                .body(request).retrieve().body(TransactionResponse.class);
    }

    void requireAccess(UUID accountId) {
        accountClient.get().uri("/accounts/{id}", accountId).retrieve().toBodilessEntity();
    }

    boolean canAccess(UUID accountId) {
        if (accountId == null) {
            return false;
        }
        try {
            requireAccess(accountId);
            return true;
        } catch (HttpClientErrorException.Forbidden | HttpClientErrorException.NotFound denied) {
            return false;
        }
    }
}

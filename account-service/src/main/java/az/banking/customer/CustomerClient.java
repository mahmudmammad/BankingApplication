package az.banking.customer;

import az.banking.common.ServiceClient;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

import java.util.UUID;

@Component
class CustomerClient implements CustomerLookup {
    private final RestClient customerClient;

    CustomerClient(RestClient.Builder restClientBuilder, @Value("${CUSTOMER_URL:http://127.0.0.1:8082}") String customerUrl) {
        customerClient = ServiceClient.create(restClientBuilder, customerUrl);
    }

    @Override
    public boolean exists(UUID customerId) {
        try {
            customerClient.get().uri("/customers/{id}", customerId).retrieve().toBodilessEntity();
            return true;
        } catch (HttpClientErrorException.NotFound missingCustomer) {
            return false;
        }
    }
}

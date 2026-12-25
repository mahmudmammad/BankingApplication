package az.banking.customer;

import az.banking.customer.repository.CustomerRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.UUID;

@Component
@RequiredArgsConstructor
public class Ownership {
    private final CustomerRepository customerRepository;

    public boolean ownsCustomerProfile(UUID customerId, String ownerSubject) {
        return ownerSubject != null && !ownerSubject.isBlank()
                && customerRepository.existsByIdAndOwnerSubject(customerId, ownerSubject);
    }
}

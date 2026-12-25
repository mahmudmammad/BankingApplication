package az.banking.customer.repository;

import az.banking.customer.model.Customer;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface CustomerRepository extends JpaRepository<Customer, UUID> {
    Optional<Customer> findByOwnerSubject(String ownerSubject);

    boolean existsByIdAndOwnerSubject(UUID customerId, String ownerSubject);
}

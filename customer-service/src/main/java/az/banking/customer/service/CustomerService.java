package az.banking.customer.service;

import az.banking.audit.AuditAction;
import az.banking.audit.AuditLog;
import az.banking.common.exception.BusinessException;
import az.banking.common.exception.ErrorCode;
import az.banking.customer.model.Customer;
import az.banking.customer.repository.CustomerRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.SQLException;
import java.util.Optional;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class CustomerService {
    private final AuditLog auditLog;
    private final CustomerRepository customerRepository;

    @Transactional
    public Customer createCustomer(String displayName) {
        return createCustomer(displayName, null);
    }

    @Transactional
    public Customer createCustomer(String displayName, String ownerSubject) {
        Customer customer = new Customer(displayName.strip(), ownerSubject);
        try {
            customerRepository.saveAndFlush(customer);
        } catch (DataIntegrityViolationException constraintViolation) {
            // The only user-supplied unique property is the authenticated subject.
            if (ownerSubject != null
                    && constraintViolation.getMostSpecificCause() instanceof SQLException sqlException
                    && "23505".equals(sqlException.getSQLState())) {
                throw new BusinessException(ErrorCode.PROFILE_ALREADY_EXISTS);
            }
            throw constraintViolation;
        }
        auditLog.success(AuditAction.CREATE_CUSTOMER, customer.getId());
        return customer;
    }

    public Optional<Customer> getCustomerByOwnerSubject(String ownerSubject) {
        return customerRepository.findByOwnerSubject(ownerSubject);
    }

    public Optional<Customer> getCustomer(UUID customerId) {
        return customerRepository.findById(customerId);
    }
}

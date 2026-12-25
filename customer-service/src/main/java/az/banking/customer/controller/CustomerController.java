package az.banking.customer.controller;

import az.banking.audit.AuditAction;
import az.banking.audit.AuditFailure;
import az.banking.common.exception.BusinessException;
import az.banking.common.exception.ErrorCode;
import az.banking.customer.dto.CreateCustomerRequest;
import az.banking.customer.model.Customer;
import az.banking.customer.service.CustomerService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.net.URI;
import java.security.Principal;
import java.util.UUID;

@RestController
@RequestMapping("/customers")
@RequiredArgsConstructor
class CustomerController {
    private final CustomerService customerService;

    @PostMapping
    @AuditFailure(AuditAction.CREATE_CUSTOMER)
    @ResponseStatus(HttpStatus.CREATED)
    public ResponseEntity<Customer> createCustomer(@Valid @RequestBody CreateCustomerRequest createCustomerRequest,
                                                    Principal principal) {
        Customer customer = customerService.createCustomer(createCustomerRequest.getDisplayName(), principal.getName());
        return ResponseEntity.created(URI.create("/customers/" + customer.getId())).body(customer);
    }

    @GetMapping("/me")
    public Customer getCurrentCustomer(Principal principal) {
        return customerService.getCustomerByOwnerSubject(principal.getName())
                .orElseThrow(() -> new BusinessException(ErrorCode.CUSTOMER_NOT_FOUND));
    }

    @GetMapping("/{customerId}")
    @PreAuthorize("hasRole('ADMIN') or @ownership.ownsCustomerProfile(#customerId, authentication.name)")
    public Customer getCustomer(@PathVariable UUID customerId) {
        return customerService.getCustomer(customerId)
                .orElseThrow(() -> new BusinessException(ErrorCode.CUSTOMER_NOT_FOUND));
    }
}

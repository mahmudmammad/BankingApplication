package az.banking.account.controller;

import az.banking.account.dto.AccountResponse;
import az.banking.account.dto.CreateAccountRequest;
import az.banking.account.model.Account;
import az.banking.account.service.AccountService;
import az.banking.audit.AuditAction;
import az.banking.audit.AuditFailure;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.net.URI;
import java.util.List;
import java.util.UUID;

@RestController
@RequiredArgsConstructor
class AccountController {
    private final AccountService accountService;

    @PostMapping("/accounts")
    @AuditFailure(AuditAction.CREATE_ACCOUNT)
    @ResponseStatus(HttpStatus.CREATED)
    public ResponseEntity<AccountResponse> createAccount(@Valid @RequestBody CreateAccountRequest createAccountRequest) {
        Account account = accountService.createAccount(
                createAccountRequest.getCustomerId(), createAccountRequest.getAccountType());
        return ResponseEntity.created(URI.create("/accounts/" + account.getId())).body(AccountResponse.from(account));
    }

    @GetMapping("/accounts/{accountId}")
    @PreAuthorize("hasRole('ADMIN') or @ownership.canAccessAccount(#accountId)")
    public AccountResponse getAccount(@PathVariable UUID accountId) {
        return AccountResponse.from(accountService.getAccount(accountId));
    }

    @GetMapping("/customers/{customerId}/accounts")
    public List<AccountResponse> listAccounts(@PathVariable UUID customerId) {
        return accountService.listAccounts(customerId).stream().map(AccountResponse::from).toList();
    }

    @PatchMapping("/accounts/{accountId}/freeze")
    @PreAuthorize("hasRole('ADMIN')")
    @AuditFailure(AuditAction.FREEZE_ACCOUNT)
    public AccountResponse freezeAccount(@PathVariable UUID accountId) {
        return AccountResponse.from(accountService.freezeAccount(accountId));
    }

    @PatchMapping("/accounts/{accountId}/unfreeze")
    @PreAuthorize("hasRole('ADMIN')")
    @AuditFailure(AuditAction.UNFREEZE_ACCOUNT)
    public AccountResponse unfreezeAccount(@PathVariable UUID accountId) {
        return AccountResponse.from(accountService.unfreezeAccount(accountId));
    }
}

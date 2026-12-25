package az.banking.account.service;

import az.banking.account.enums.AccountType;
import az.banking.account.exception.AccountNotFoundException;
import az.banking.account.exception.CustomerNotFoundException;
import az.banking.account.model.Account;
import az.banking.account.repository.AccountRepository;
import az.banking.audit.AuditAction;
import az.banking.audit.AuditLog;
import az.banking.customer.CustomerLookup;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AccountService {
    private final AuditLog auditLog;
    private final AccountRepository accountRepository;
    private final CustomerLookup customerLookup;

    @Transactional
    public Account createAccount(UUID customerId, AccountType accountType) {
        validateCustomerExists(customerId);
        Account account = accountRepository.saveAndFlush(new Account(customerId, accountType));
        auditLog.success(AuditAction.CREATE_ACCOUNT, account.getId());
        return account;
    }

    public Account getAccount(UUID accountId) {
        return accountRepository.findById(accountId).orElseThrow(AccountNotFoundException::new);
    }

    public List<Account> listAccounts(UUID customerId) {
        validateCustomerExists(customerId);
        return accountRepository.findAllByCustomerIdOrderByCreatedAtAsc(customerId);
    }

    @Transactional
    public Account freezeAccount(UUID accountId) {
        Account account = lockAccount(accountId);
        account.freeze();
        auditLog.success(AuditAction.FREEZE_ACCOUNT, accountId);
        return account;
    }

    @Transactional
    public Account unfreezeAccount(UUID accountId) {
        Account account = lockAccount(accountId);
        account.unfreeze();
        auditLog.success(AuditAction.UNFREEZE_ACCOUNT, accountId);
        return account;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public Account lockAccount(UUID accountId) {
        return accountRepository.findLockedById(accountId).orElseThrow(AccountNotFoundException::new);
    }

    private void validateCustomerExists(UUID customerId) {
        if (!customerLookup.exists(customerId)) {
            throw new CustomerNotFoundException();
        }
    }
}

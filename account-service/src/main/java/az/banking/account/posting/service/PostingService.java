package az.banking.account.posting.service;

import az.banking.account.exception.InvalidAmountException;
import az.banking.account.model.Account;
import az.banking.account.posting.model.Posting;
import az.banking.account.posting.repository.PostingRepository;
import az.banking.account.service.AccountService;
import az.banking.audit.AuditAction;
import az.banking.audit.AuditLog;
import az.banking.common.exception.BusinessException;
import az.banking.common.exception.ErrorCode;
import az.banking.outbox.TransactionOutbox;
import az.banking.transaction.enums.TransactionType;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class PostingService {
    private final AccountService accountService;
    private final PostingRepository postingRepository;
    private final TransactionOutbox transactionOutbox;
    private final AuditLog auditLog;

    @Transactional
    public Posting deposit(UUID accountId, BigDecimal amount, String idempotencyKey) {
        return changeBalance(accountId, amount, idempotencyKey, TransactionType.DEPOSIT);
    }

    @Transactional
    public Posting withdraw(UUID accountId, BigDecimal amount, String idempotencyKey) {
        return changeBalance(accountId, amount, idempotencyKey, TransactionType.WITHDRAWAL);
    }

    private Posting changeBalance(UUID accountId, BigDecimal amount, String idempotencyKey, TransactionType type) {
        validateRequest(accountId, amount, idempotencyKey);
        Account account = accountService.lockAccount(accountId);
        var previous = findMatchingPosting(accountId, null, idempotencyKey, type, amount);
        if (previous.isPresent()) {
            return previous.get();
        }

        switch (type) {
            case DEPOSIT -> account.deposit(amount);
            case WITHDRAWAL -> account.withdraw(amount);
            default -> throw new IllegalArgumentException("Expected deposit or withdrawal");
        }
        return savePosting(new Posting(accountId, null, idempotencyKey, type, amount));
    }

    @Transactional
    public Posting transfer(UUID sourceAccountId, UUID destinationAccountId,
                                BigDecimal amount, String idempotencyKey) {
        validateRequest(sourceAccountId, amount, idempotencyKey);
        if (destinationAccountId == null || sourceAccountId.equals(destinationAccountId)) {
            throw new BusinessException(ErrorCode.INVALID_TRANSFER);
        }

        // Opposite transfers must acquire the same locks in the same order.
        Account sourceAccount;
        Account destinationAccount;
        if (sourceAccountId.compareTo(destinationAccountId) < 0) {
            sourceAccount = accountService.lockAccount(sourceAccountId);
            destinationAccount = accountService.lockAccount(destinationAccountId);
        } else {
            destinationAccount = accountService.lockAccount(destinationAccountId);
            sourceAccount = accountService.lockAccount(sourceAccountId);
        }

        var previous = findMatchingPosting(sourceAccountId, destinationAccountId,
                idempotencyKey, TransactionType.TRANSFER, amount);
        if (previous.isPresent()) {
            return previous.get();
        }

        sourceAccount.withdraw(amount);
        destinationAccount.deposit(amount);
        return savePosting(new Posting(sourceAccountId, destinationAccountId,
                idempotencyKey, TransactionType.TRANSFER, amount));
    }

    private Posting savePosting(Posting posting) {
        Posting savedPosting = postingRepository.saveAndFlush(posting);
        transactionOutbox.enqueue(savedPosting);
        AuditAction action = switch (savedPosting.getType()) {
            case DEPOSIT -> AuditAction.DEPOSIT;
            case WITHDRAWAL -> AuditAction.WITHDRAWAL;
            case TRANSFER -> AuditAction.TRANSFER;
        };
        auditLog.success(action, savedPosting.getId());
        return savedPosting;
    }

    private void validateRequest(UUID accountId, BigDecimal amount, String idempotencyKey) {
        if (idempotencyKey == null || idempotencyKey.isBlank() || idempotencyKey.length() > 128) {
            throw new BusinessException(ErrorCode.INVALID_IDEMPOTENCY_KEY);
        }
        if (accountId == null) {
            throw new BusinessException(ErrorCode.INVALID_ACCOUNT_ID);
        }
        if (amount == null || amount.scale() > 2) {
            throw new InvalidAmountException();
        }
    }

    private Optional<Posting> findMatchingPosting(UUID accountId, UUID destinationAccountId,
                                                           String idempotencyKey, TransactionType type,
                                                           BigDecimal amount) {
        var existingPosting = postingRepository.findByAccountIdAndRequestKey(accountId, idempotencyKey);
        existingPosting.ifPresent(previous -> {
            if (previous.getType() != type
                    || !Objects.equals(previous.getDestinationAccountId(), destinationAccountId)
                    || previous.getAmount().compareTo(amount) != 0) {
                throw new BusinessException(ErrorCode.IDEMPOTENCY_CONFLICT);
            }
        });
        return existingPosting;
    }
}

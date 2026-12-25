package az.banking.transaction.service;

import az.banking.common.exception.BusinessException;
import az.banking.common.exception.ErrorCode;
import az.banking.transaction.dto.AmountRequest;
import az.banking.transaction.dto.TransactionResponse;
import az.banking.transaction.dto.TransferRequest;
import az.banking.transaction.repository.TransactionHistory;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class TransactionService {
    private final AccountClient accountClient;
    private final TransactionHistory transactionHistory;

    public TransactionResponse deposit(AmountRequest amountRequest, String idempotencyKey) {
        return submit("deposit", amountRequest, idempotencyKey);
    }

    public TransactionResponse withdraw(AmountRequest amountRequest, String idempotencyKey) {
        return submit("withdraw", amountRequest, idempotencyKey);
    }

    public TransactionResponse transfer(TransferRequest transferRequest, String idempotencyKey) {
        return submit("transfer", transferRequest, idempotencyKey);
    }

    private TransactionResponse submit(String operation, Object request, String idempotencyKey) {
        TransactionResponse result = accountClient.post(operation, request, idempotencyKey);
        transactionHistory.store(result);
        return result;
    }

    public TransactionResponse getTransaction(UUID transactionId) {
        var transaction = transactionHistory.findById(transactionId)
                .orElseThrow(() -> new BusinessException(ErrorCode.TRANSACTION_NOT_FOUND));
        if (!accountClient.canAccess(transaction.getAccountId())
                && !accountClient.canAccess(transaction.getDestinationAccountId())) {
            throw new AccessDeniedException("Not a transaction participant");
        }
        return transaction;
    }

    public List<TransactionResponse> getTransactionHistory(UUID accountId, int page, int size) {
        if (page < 0 || size < 1 || size > 100) {
            throw new BusinessException(ErrorCode.INVALID_PAGE);
        }
        accountClient.requireAccess(accountId);
        return transactionHistory.findByAccount(accountId, size, (long) page * size);
    }
}

package az.banking.transaction.controller;

import az.banking.transaction.dto.AmountRequest;
import az.banking.transaction.dto.TransactionResponse;
import az.banking.transaction.dto.TransferRequest;
import az.banking.transaction.service.TransactionService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequiredArgsConstructor
class TransactionController {
    private final TransactionService transactionService;

    @PostMapping("/api/transactions/deposit")
    public TransactionResponse deposit(@RequestHeader("Idempotency-Key") String idempotencyKey,
                                       @Valid @RequestBody AmountRequest amountRequest) {
        return transactionService.deposit(amountRequest, idempotencyKey);
    }

    @PostMapping("/api/transactions/withdraw")
    public TransactionResponse withdraw(@RequestHeader("Idempotency-Key") String idempotencyKey,
                                        @Valid @RequestBody AmountRequest amountRequest) {
        return transactionService.withdraw(amountRequest, idempotencyKey);
    }

    @PostMapping({"/api/transactions/transfer", "/transfers"})
    public TransactionResponse transfer(@RequestHeader("Idempotency-Key") String idempotencyKey,
                                        @Valid @RequestBody TransferRequest transferRequest) {
        return transactionService.transfer(transferRequest, idempotencyKey);
    }

    @GetMapping("/api/transactions/{transactionId}")
    public TransactionResponse getTransaction(@PathVariable UUID transactionId) {
        return transactionService.getTransaction(transactionId);
    }

    @GetMapping({"/api/accounts/{accountId}/transactions", "/accounts/{accountId}/transactions"})
    public List<TransactionResponse> getTransactionHistory(
            @PathVariable UUID accountId, @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "50") int size) {
        return transactionService.getTransactionHistory(accountId, page, size);
    }
}

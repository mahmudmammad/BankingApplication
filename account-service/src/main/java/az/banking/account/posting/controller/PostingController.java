package az.banking.account.posting.controller;

import az.banking.account.posting.PostingMapper;
import az.banking.account.posting.service.PostingService;
import az.banking.audit.AuditAction;
import az.banking.audit.AuditFailure;
import az.banking.transaction.dto.AmountRequest;
import az.banking.transaction.dto.TransactionResponse;
import az.banking.transaction.dto.TransferRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
class PostingController {
    private final PostingService postingService;

    @PostMapping("/internal/postings/deposit")
    @PreAuthorize("hasRole('ADMIN')")
    @AuditFailure(AuditAction.DEPOSIT)
    public TransactionResponse deposit(@RequestHeader("Idempotency-Key") String idempotencyKey,
                                       @Valid @RequestBody AmountRequest amountRequest) {
        return PostingMapper.toResponse(postingService.deposit(
                amountRequest.getAccountId(), amountRequest.getAmount(), idempotencyKey));
    }

    @PostMapping("/internal/postings/withdraw")
    @PreAuthorize("hasRole('ADMIN') or @ownership.canAccessAccount(#amountRequest.accountId)")
    @AuditFailure(AuditAction.WITHDRAWAL)
    public TransactionResponse withdraw(@RequestHeader("Idempotency-Key") String idempotencyKey,
                                        @Valid @RequestBody AmountRequest amountRequest) {
        return PostingMapper.toResponse(postingService.withdraw(
                amountRequest.getAccountId(), amountRequest.getAmount(), idempotencyKey));
    }

    @PostMapping("/internal/postings/transfer")
    @PreAuthorize("hasRole('ADMIN') or @ownership.canAccessAccount(#transferRequest.sourceAccountId)")
    @AuditFailure(AuditAction.TRANSFER)
    public TransactionResponse transfer(@RequestHeader("Idempotency-Key") String idempotencyKey,
                                        @Valid @RequestBody TransferRequest transferRequest) {
        return PostingMapper.toResponse(postingService.transfer(
                transferRequest.getSourceAccountId(), transferRequest.getDestinationAccountId(),
                transferRequest.getAmount(), idempotencyKey));
    }
}

package az.banking.transaction;

import az.banking.transaction.dto.TransactionResponse;
import az.banking.transaction.enums.TransactionType;
import lombok.Getter;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Getter
public final class TransactionCompletedEvent {
    private final UUID transactionId;
    private final TransactionType type;
    private final BigDecimal amount;
    private final String currency;
    private final Instant completedAt;

    public TransactionCompletedEvent(TransactionResponse transaction) {
        transactionId = transaction.getId();
        type = transaction.getType();
        amount = transaction.getAmount();
        currency = transaction.getCurrency();
        completedAt = transaction.getCreatedAt();
    }
}

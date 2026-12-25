package az.notifications;

import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Getter
@Setter
public class TransactionCompletedEvent {
    public enum TransactionType { DEPOSIT, WITHDRAWAL, TRANSFER }

    private UUID transactionId;
    private TransactionType type;
    private BigDecimal amount;
    private String currency;
    private Instant completedAt;

    public boolean isValid() {
        return transactionId != null && type != null && completedAt != null && "AZN".equals(currency)
                && amount != null && amount.signum() > 0 && amount.scale() == 2 && amount.precision() <= 19;
    }
}

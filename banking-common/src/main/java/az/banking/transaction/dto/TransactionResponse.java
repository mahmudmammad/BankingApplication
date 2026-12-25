package az.banking.transaction.dto;

import az.banking.transaction.enums.TransactionType;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class TransactionResponse {
    private UUID id;
    private TransactionType type;
    private UUID accountId;
    private UUID destinationAccountId;
    private BigDecimal amount;
    private String currency;
    private Instant createdAt;
}

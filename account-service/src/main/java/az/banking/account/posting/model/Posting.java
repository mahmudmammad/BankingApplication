package az.banking.account.posting.model;

import az.banking.transaction.enums.TransactionType;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "account_transactions")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Posting {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;
    private UUID accountId;
    private UUID destinationAccountId;
    private String requestKey;

    @Enumerated(EnumType.STRING)
    private TransactionType type;

    @Column(precision = 19, scale = 2)
    private BigDecimal amount;

    @CreationTimestamp
    private Instant createdAt;

    public Posting(UUID accountId, UUID destinationAccountId, String requestKey,
                       TransactionType type, BigDecimal amount) {
        this.accountId = accountId;
        this.destinationAccountId = destinationAccountId;
        this.requestKey = requestKey;
        this.type = type;
        this.amount = amount.setScale(2);
    }
}

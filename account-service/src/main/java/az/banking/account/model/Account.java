package az.banking.account.model;

import az.banking.account.enums.AccountStatus;
import az.banking.account.enums.AccountType;
import az.banking.account.exception.*;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "accounts")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Account {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Version
    private long version;

    private UUID customerId;
    private String accountNumber;

    @Column(precision = 19, scale = 2)
    private BigDecimal balance;

    private String currency;

    @Enumerated(EnumType.STRING)
    private AccountType accountType;

    @Enumerated(EnumType.STRING)
    private AccountStatus status;

    @CreationTimestamp
    private Instant createdAt;

    @UpdateTimestamp
    private Instant updatedAt;

    public Account(UUID customerId, AccountType accountType) {
        this.customerId = customerId;
        this.accountType = accountType;
        accountNumber = UUID.randomUUID().toString().replace("-", "");
        balance = BigDecimal.ZERO.setScale(2);
        currency = "AZN";
        status = AccountStatus.ACTIVE;
    }

    public void deposit(BigDecimal amount) {
        validateAmount(amount);
        BigDecimal updatedBalance = balance.add(amount);
        if (updatedBalance.precision() > 19) {
            throw new InvalidAmountException();
        }
        balance = updatedBalance;
    }

    public void withdraw(BigDecimal amount) {
        validateAmount(amount);
        if (balance.compareTo(amount) < 0) {
            throw new InsufficientBalanceException();
        }
        balance = balance.subtract(amount);
    }

    private void validateAmount(BigDecimal amount) {
        if (status != AccountStatus.ACTIVE) {
            throw new InvalidAccountStatusException();
        }
        if (amount == null || amount.signum() <= 0 || amount.scale() > 2
                || (long) amount.precision() - amount.scale() > 17) {
            throw new InvalidAmountException();
        }
    }

    public void freeze() {
        if (status != AccountStatus.ACTIVE) {
            throw new InvalidAccountStatusException();
        }
        status = AccountStatus.FROZEN;
    }

    public void unfreeze() {
        if (status != AccountStatus.FROZEN) {
            throw new InvalidAccountStatusException();
        }
        status = AccountStatus.ACTIVE;
    }
}

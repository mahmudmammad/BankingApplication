package az.banking.account.dto;

import az.banking.account.enums.AccountStatus;
import az.banking.account.enums.AccountType;
import az.banking.account.model.Account;
import lombok.Value;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Value
public class AccountResponse {
    UUID id;
    UUID customerId;
    String accountNumber;
    BigDecimal balance;
    String currency;
    AccountType accountType;
    AccountStatus status;
    Instant createdAt;
    Instant updatedAt;

    public static AccountResponse from(Account account) {
        return new AccountResponse(account.getId(), account.getCustomerId(), account.getAccountNumber(),
                account.getBalance(), account.getCurrency(), account.getAccountType(), account.getStatus(),
                account.getCreatedAt(), account.getUpdatedAt());
    }
}

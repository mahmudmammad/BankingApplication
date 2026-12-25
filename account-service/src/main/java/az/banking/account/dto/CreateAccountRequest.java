package az.banking.account.dto;

import az.banking.account.enums.AccountType;
import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.Setter;

import java.util.UUID;

@Getter
@Setter
public class CreateAccountRequest {
    @NotNull
    private UUID customerId;

    @NotNull
    private AccountType accountType;
}

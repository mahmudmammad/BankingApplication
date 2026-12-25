package az.banking.transaction.dto;

import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.util.UUID;

@Getter
@Setter
public class AmountRequest {
    @NotNull
    private UUID accountId;

    @NotNull
    private BigDecimal amount;
}

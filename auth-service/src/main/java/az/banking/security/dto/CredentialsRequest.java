package az.banking.security.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class CredentialsRequest {
    @NotNull
    @Pattern(regexp = "[a-zA-Z0-9._-]{3,64}")
    private String username;

    @NotNull
    @Pattern(regexp = "[ -~]{12,72}")
    private String password;
}

package az.banking.security.dto;

import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public final class AccessTokenResponse {
    private final String accessToken;
    private final String tokenType;
    private final long expiresIn;
}

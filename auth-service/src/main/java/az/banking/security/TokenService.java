package az.banking.security;

import az.banking.security.dto.AccessTokenResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;

@Service
@RequiredArgsConstructor
class TokenService {
    private static final Duration LIFETIME = Duration.ofMinutes(15);
    private final JwtEncoder jwtEncoder;

    AccessTokenResponse generateAccessToken(Authentication authentication) {
        Instant issuedAt = Instant.now();
        var jwtClaims = JwtClaimsSet.builder()
                .issuer(JwtConfig.ISSUER)
                .subject(authentication.getName())
                .issuedAt(issuedAt)
                .expiresAt(issuedAt.plus(LIFETIME))
                .claim("authorities", authentication.getAuthorities().stream().map(GrantedAuthority::getAuthority).toList())
                .build();
        var jwsHeader = JwsHeader.with(SignatureAlgorithm.RS256).build();
        var accessToken = jwtEncoder.encode(JwtEncoderParameters.from(jwsHeader, jwtClaims));
        return new AccessTokenResponse(accessToken.getTokenValue(), "Bearer", LIFETIME.toSeconds());
    }
}

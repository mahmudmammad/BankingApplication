package az.banking.security;

import com.nimbusds.jose.jwk.JWKSet;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequiredArgsConstructor
class PublicKeyController {
    private final JWKSet publicKeys;

    @GetMapping("/internal/jwks")
    Map<String, Object> publicKeys() {
        return publicKeys.toJSONObject();
    }
}

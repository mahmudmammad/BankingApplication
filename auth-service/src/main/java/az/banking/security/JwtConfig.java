package az.banking.security;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

import org.springframework.beans.factory.annotation.Value;

import java.io.IOException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.ParseException;
import java.util.UUID;

@Configuration
class JwtConfig {
    static final String ISSUER = "banking-api";

    @Bean
    RSAKey signingKey(@Value("${auth.key-directory:./data}") Path keyDirectory)
            throws JOSEException, IOException, ParseException {
        Files.createDirectories(keyDirectory);
        Path keyFile = keyDirectory.resolve("signing.jwk");
        if (Files.notExists(keyFile)) {
            Path temporaryKey = Files.createTempFile(keyDirectory, "signing-", ".tmp");
            try {
                RSAKey generatedKey = new RSAKeyGenerator(2048).keyID(UUID.randomUUID().toString()).generate();
                Files.writeString(temporaryKey, generatedKey.toJSONString());
                // Publish the complete key without replacing a concurrent initializer's key.
                Files.createLink(keyFile, temporaryKey);
            } catch (FileAlreadyExistsException initializedConcurrently) {
                // All instances sharing this directory load the winning key below.
            } finally {
                Files.deleteIfExists(temporaryKey);
            }
        }
        RSAKey signingKey = RSAKey.parse(Files.readString(keyFile));
        if (!signingKey.isPrivate() || signingKey.getKeyID() == null) {
            throw new IllegalStateException("Missing private signing key or key ID");
        }
        return signingKey;
    }

    @Bean
    JwtEncoder jwtEncoder(RSAKey signingKey) {
        return new NimbusJwtEncoder(new ImmutableJWKSet<>(new JWKSet(signingKey)));
    }

    @Bean
    JWKSet publicKeys(RSAKey signingKey) {
        return new JWKSet(signingKey.toPublicJWK());
    }
}

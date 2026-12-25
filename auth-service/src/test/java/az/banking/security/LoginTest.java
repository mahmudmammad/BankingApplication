package az.banking.security;

import com.jayway.jsonpath.JsonPath;
import com.nimbusds.jose.jwk.JWKSet;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.test.web.servlet.MockMvc;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {"spring.datasource.url=jdbc:h2:mem:logins;MODE=PostgreSQL",
        "auth.key-directory=target/test-keys"})
@AutoConfigureMockMvc
class LoginTest {
    @Autowired MockMvc mockMvc;
    @Autowired JdbcTemplate jdbcTemplate;

    @Test
    void issuesSignedTokenAndAuditsBothLoginOutcomes() throws Exception {
        String username = "user-" + UUID.randomUUID();
        String credentials = """
                {"username":"%s","password":"local-test-password"}
                """.formatted(username);
        mockMvc.perform(post("/auth/register").contentType(APPLICATION_JSON).content(credentials))
                .andExpect(status().isCreated());
        mockMvc.perform(post("/auth/login").contentType(APPLICATION_JSON)
                        .content(credentials.replace("local-test-password", "incorrect-password")))
                .andExpect(status().isUnauthorized());
        String response = mockMvc.perform(post("/auth/login").contentType(APPLICATION_JSON).content(credentials))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.expiresIn").value(900))
                .andReturn().getResponse().getContentAsString();
        String token = JsonPath.read(response, "$.accessToken");
        String keys = mockMvc.perform(get("/internal/jwks")).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        var publicKey = JWKSet.parse(keys).getKeys().getFirst().toRSAKey();
        assertThat(publicKey.isPrivate()).isFalse();
        var jwt = NimbusJwtDecoder.withPublicKey(publicKey.toRSAPublicKey()).build().decode(token);
        assertThat(jwt.getSubject()).startsWith("local:");
        assertThat(jwt.getClaimAsStringList("authorities")).containsExactly("ROLE_CUSTOMER");
        var attempts = jdbcTemplate.queryForList("SELECT actor, outcome FROM audit_log WHERE action='LOGIN'");
        assertThat(attempts).hasSize(2);
        assertThat(attempts.toString()).contains("FAILED", "anonymous", "SUCCESS", jwt.getSubject())
                .doesNotContain(username, "local-test-password", token);
    }

    @Test
    void reusesSigningKeyOnRestart(@org.junit.jupiter.api.io.TempDir java.nio.file.Path directory) throws Exception {
        var originalKey = new JwtConfig().signingKey(directory);
        var restartedKey = new JwtConfig().signingKey(directory);
        assertThat(restartedKey.toPublicJWK()).isEqualTo(originalKey.toPublicJWK());
        assertThat(restartedKey.isPrivate()).isTrue();
    }
}

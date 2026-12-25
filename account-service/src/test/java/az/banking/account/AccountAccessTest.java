package az.banking.account;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.client.AutoConfigureMockRestServiceServer;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.util.UUID;

import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {"spring.datasource.url=jdbc:h2:mem:access;MODE=PostgreSQL", "CUSTOMER_URL=http://customer"})
@AutoConfigureMockMvc
@AutoConfigureMockRestServiceServer
class AccountAccessTest {
    @Autowired MockMvc mockMvc;
    @Autowired MockRestServiceServer customerServer;
    @Autowired ObjectMapper objectMapper;

    @Test
    void checksCustomerOwnershipWithTheCallingUsersToken() throws Exception {
        UUID customerId = UUID.randomUUID();
        String profileUrl = "http://customer/customers/" + customerId;
        customerServer.expect(requestTo(profileUrl)).andExpect(header("Authorization", "Bearer owner"))
                .andRespond(withSuccess());
        customerServer.expect(requestTo(profileUrl)).andExpect(header("Authorization", "Bearer stranger"))
                .andRespond(withStatus(HttpStatus.FORBIDDEN));
        var response = mockMvc.perform(post("/accounts").with(customerToken("owner"))
                        .contentType(APPLICATION_JSON).content("""
                                {"customerId":"%s","accountType":"CURRENT"}
                                """.formatted(customerId)))
                .andExpect(status().isCreated()).andReturn().getResponse();
        String accountId = objectMapper.readTree(response.getContentAsString()).get("id").asText();
        mockMvc.perform(get("/accounts/{id}", accountId).with(customerToken("stranger")))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/internal/postings/deposit").with(customerToken("owner"))
                        .header("Idempotency-Key", "deposit").contentType(APPLICATION_JSON)
                        .content("""
                                {"accountId":"%s","amount":10}
                                """.formatted(accountId)))
                .andExpect(status().isForbidden());
        customerServer.verify();
    }

    private RequestPostProcessor customerToken(String subject) {
        return jwt().jwt(token -> token.tokenValue(subject).subject(subject))
                .authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER"));
    }
}

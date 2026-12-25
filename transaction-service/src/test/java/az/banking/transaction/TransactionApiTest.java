package az.banking.transaction;

import az.banking.transaction.repository.TransactionHistory;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.client.AutoConfigureMockRestServiceServer;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.web.servlet.MockMvc;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {"spring.datasource.url=jdbc:h2:mem:transfer;MODE=PostgreSQL",
        "ACCOUNT_URL=http://account", "spring.kafka.listener.auto-startup=false"})
@ActiveProfiles("kafka")
@AutoConfigureMockMvc
@AutoConfigureMockRestServiceServer
class TransactionApiTest {
    @Autowired MockMvc mockMvc;
    @Autowired MockRestServiceServer accountServer;
    @Autowired TransactionHistory transactionHistory;

    @ParameterizedTest
    @CsvSource({"deposit,DEPOSIT,ROLE_ADMIN", "withdraw,WITHDRAWAL,ROLE_CUSTOMER"})
    void postsBalanceChangeAndReadsTransactionAndHistory(String operation, String transactionType,
                                                        String authority) throws Exception {
        UUID accountId = UUID.randomUUID();
        UUID transactionId = UUID.randomUUID();
        String amountRequest = """
                {"accountId":"%s","amount":10.00}
                """.formatted(accountId);
        String postingResponse = """
                {"id":"%s","type":"%s","accountId":"%s","amount":10.00,
                 "currency":"AZN","createdAt":"2026-01-01T00:00:00Z"}
                """.formatted(transactionId, transactionType, accountId);
        var caller = jwt().jwt(token -> token.tokenValue("caller").subject("caller"))
                .authorities(new SimpleGrantedAuthority(authority));
        accountServer.expect(requestTo("http://account/internal/postings/" + operation))
                .andExpect(header("Authorization", "Bearer caller"))
                .andExpect(header("Idempotency-Key", operation))
                .andExpect(content().json(amountRequest))
                .andRespond(withSuccess(postingResponse, APPLICATION_JSON));
        accountServer.expect(org.springframework.test.web.client.ExpectedCount.times(3),
                        requestTo("http://account/accounts/" + accountId))
                .andExpect(header("Authorization", "Bearer caller"))
                .andRespond(withSuccess());

        mockMvc.perform(post("/api/transactions/" + operation).with(caller)
                        .header("Idempotency-Key", operation).contentType(APPLICATION_JSON).content(amountRequest))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(transactionId.toString()));
        mockMvc.perform(get("/api/transactions/{transactionId}", transactionId).with(caller))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.type").value(transactionType))
                .andExpect(jsonPath("$.accountId").value(accountId.toString()));
        for (String historyPath : new String[]{"/accounts/{accountId}/transactions", "/api/accounts/{accountId}/transactions"}) {
            mockMvc.perform(get(historyPath, accountId).with(caller))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$[0].id").value(transactionId.toString()));
        }
        accountServer.verify();
    }

    @ParameterizedTest
    @ValueSource(strings = {"/transfers", "/api/transactions/transfer"})
    void forwardsTransferWithOriginalCredentialsAndRetryKey(String transferPath) throws Exception {
        UUID sourceAccountId = UUID.randomUUID();
        UUID destinationAccountId = UUID.randomUUID();
        UUID transactionId = UUID.randomUUID();
        String transfer = """
                {"sourceAccountId":"%s","destinationAccountId":"%s","amount":25.00}
                """.formatted(sourceAccountId, destinationAccountId);
        String posting = """
                {"id":"%s","type":"TRANSFER","accountId":"%s","destinationAccountId":"%s",
                 "amount":25.00,"currency":"AZN","createdAt":"2026-01-01T00:00:00Z"}
                """.formatted(transactionId, sourceAccountId, destinationAccountId);
        accountServer.expect(requestTo("http://account/internal/postings/transfer"))
                .andExpect(header("Authorization", "Bearer sender"))
                .andExpect(header("Idempotency-Key", "first-transfer"))
                .andExpect(content().json(transfer))
                .andRespond(withSuccess(posting, APPLICATION_JSON));

        var sender = jwt().jwt(token -> token.tokenValue("sender").subject("sender"))
                .authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER"));
        mockMvc.perform(post(transferPath).with(sender).contentType(APPLICATION_JSON)
                        .header("Idempotency-Key", "first-transfer").content(transfer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(transactionId.toString()));
        accountServer.verify();
        assertThat(transactionHistory.findByAccount(destinationAccountId, 50, 0)).hasSize(1);
    }

    @ParameterizedTest
    @CsvSource({"-1,10","0,0","0,101"})
    void rejectsInvalidHistoryPages(int page, int size) throws Exception {
        mockMvc.perform(get("/accounts/{accountId}/transactions", UUID.randomUUID())
                        .param("page", Integer.toString(page)).param("size", Integer.toString(size))
                        .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER"))))
                .andExpect(status().isBadRequest());
    }
}

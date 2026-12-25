package az.banking.transaction.service;

import az.banking.outbox.kafka.KafkaPublisher;
import az.banking.outbox.kafka.KafkaTopics;
import az.banking.transaction.PostingListener;
import az.banking.transaction.dto.AmountRequest;
import az.banking.transaction.repository.TransactionHistory;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.math.BigDecimal;
import java.util.UUID;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.*;

@SpringBootTest(properties = "spring.datasource.url=jdbc:h2:mem:history;MODE=PostgreSQL")
class TransactionBoundaryTest {
    @Autowired TransactionHistory transactionHistory;
    @Autowired ObjectMapper objectMapper;

    @Test
    @WithMockUser(roles = "ADMIN")
    void synchronousResponseAndKafkaReplayUseOneHistoryRow() throws Exception {
        UUID transactionId = UUID.randomUUID();
        UUID accountId = UUID.randomUUID();
        String payload = """
                {"id":"%s","type":"DEPOSIT","accountId":"%s","amount":10.00,
                 "currency":"AZN","createdAt":"2026-01-01T00:00:00Z"}
                """.formatted(transactionId, accountId);
        var restClientBuilder = RestClient.builder();
        var mockRestServer = MockRestServiceServer.bindTo(restClientBuilder).build();
        var transactionService = new TransactionService(new AccountClient(restClientBuilder, "http://account"), transactionHistory);
        mockRestServer.expect(requestTo("http://account/internal/postings/deposit"))
                .andExpect(header("Idempotency-Key", "fund"))
                .andRespond(withSuccess(payload, APPLICATION_JSON));
        mockRestServer.expect(requestTo("http://account/accounts/" + accountId)).andRespond(withSuccess());
        var amountRequest = new AmountRequest();
        amountRequest.setAccountId(accountId);
        amountRequest.setAmount(BigDecimal.TEN);
        assertThat(transactionService.deposit(amountRequest, "fund").getId()).isEqualTo(transactionId);
        KafkaPublisher kafkaPublisher = mock(KafkaPublisher.class);
        new PostingListener(transactionHistory, objectMapper, kafkaPublisher).acceptPosting(payload);
        assertThat(transactionService.getTransactionHistory(accountId, 0, 50)).hasSize(1);
        verify(kafkaPublisher).sendAndAwaitAcknowledgement(eq(KafkaTopics.TRANSACTIONS), eq(transactionId),
                argThat(receipt -> receipt.contains("10.00") && !receipt.contains("accountId")));
        mockRestServer.verify();
    }

    @Test
    void lostResponseIsRecoveredAndOnlyParticipantsCanRead() throws Exception {
        UUID transactionId = UUID.randomUUID();
        UUID sourceAccountId = UUID.randomUUID();
        UUID destinationAccountId = UUID.randomUUID();
        String payload = """
                {"id":"%s","type":"TRANSFER","accountId":"%s","destinationAccountId":"%s",
                 "amount":25.00,"currency":"AZN","createdAt":"2026-01-01T00:00:00Z"}
                """.formatted(transactionId, sourceAccountId, destinationAccountId);
        var postingListener = new PostingListener(transactionHistory, objectMapper, mock(KafkaPublisher.class));
        postingListener.acceptPosting(payload);
        postingListener.acceptPosting(payload);
        assertThat(transactionHistory.findByAccount(sourceAccountId, 50, 0)).hasSize(1);
        assertThat(transactionHistory.findByAccount(destinationAccountId, 50, 0)).hasSize(1);
        var restClientBuilder = RestClient.builder();
        var mockRestServer = MockRestServiceServer.bindTo(restClientBuilder).build();
        var transactionService = new TransactionService(new AccountClient(restClientBuilder, "http://account"), transactionHistory);
        String url = "http://account/accounts/";
        mockRestServer.expect(requestTo(url + sourceAccountId)).andRespond(withStatus(HttpStatus.FORBIDDEN));
        mockRestServer.expect(requestTo(url + destinationAccountId)).andRespond(withSuccess());
        mockRestServer.expect(requestTo(url + sourceAccountId)).andRespond(withStatus(HttpStatus.FORBIDDEN));
        mockRestServer.expect(requestTo(url + destinationAccountId)).andRespond(withStatus(HttpStatus.FORBIDDEN));
        assertThat(transactionService.getTransaction(transactionId).getId()).isEqualTo(transactionId);
        assertThatThrownBy(() -> transactionService.getTransaction(transactionId)).isInstanceOf(AccessDeniedException.class);
        mockRestServer.verify();
    }
}

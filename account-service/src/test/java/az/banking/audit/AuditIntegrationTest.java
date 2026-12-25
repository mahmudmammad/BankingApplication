package az.banking.audit;

import az.banking.account.enums.AccountType;
import az.banking.account.posting.service.PostingService;
import az.banking.account.service.AccountService;
import az.banking.customer.CustomerLookup;
import az.banking.outbox.TransactionOutbox;
import az.banking.outbox.kafka.AuditRelay;
import az.banking.outbox.kafka.KafkaOutboxRelay;
import az.banking.outbox.kafka.KafkaPublisher;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = "spring.datasource.url=jdbc:h2:mem:audit;MODE=PostgreSQL")
@AutoConfigureMockMvc
class AuditIntegrationTest {
    @Autowired MockMvc mockMvc;
    @Autowired AuditLog auditLog;
    @Autowired AccountService accountService;
    @MockitoBean CustomerLookup customerLookup;
    @Autowired PostingService postingService;
    @Autowired TransactionTemplate transactionTemplate;
    @Autowired TransactionOutbox transactionOutbox;
    @Autowired JdbcTemplate jdbcTemplate;
    @Autowired ObjectMapper objectMapper;

    @Test
    void adminCanTraceDeniedAndSuccessfulStatusChanges() throws Exception {
        UUID customerId = UUID.randomUUID();
        when(customerLookup.exists(customerId)).thenReturn(true);
        UUID accountId = accountService.createAccount(customerId, AccountType.CURRENT).getId();
        var customerLogin = user("owner").roles("CUSTOMER");
        var adminLogin = user("operator").roles("ADMIN");
        mockMvc.perform(patch("/accounts/{id}/freeze", accountId).with(customerLogin))
                .andExpect(status().isForbidden());
        mockMvc.perform(patch("/accounts/{id}/freeze", accountId).with(adminLogin)).andExpect(status().isOk());
        mockMvc.perform(patch("/accounts/{id}/unfreeze", accountId).with(adminLogin)).andExpect(status().isOk());
        assertThat(auditLog.recentEvents(accountId)).extracting(AuditEvent::getAction, AuditEvent::getActor,
                AuditEvent::getOutcome).contains(
                tuple("FREEZE_ACCOUNT", "owner", "DENIED"),
                tuple("FREEZE_ACCOUNT", "operator", "SUCCESS"),
                tuple("UNFREEZE_ACCOUNT", "operator", "SUCCESS"));
    }

    @Test
    void rollbackAndRetryLeaveOneCommittedTransfer() {
        UUID customerId = UUID.randomUUID();
        when(customerLookup.exists(customerId)).thenReturn(true);
        UUID sourceId = accountService.createAccount(customerId, AccountType.CURRENT).getId();
        UUID destinationId = accountService.createAccount(customerId, AccountType.SAVINGS).getId();
        postingService.deposit(sourceId, BigDecimal.TEN, "fund");
        UUID rolledBackId = transactionTemplate.execute(status -> {
            var transfer = postingService.transfer(sourceId, destinationId, BigDecimal.ONE, "retry");
            status.setRollbackOnly();
            return transfer.getId();
        });
        assertThat(auditLog.recentEvents(rolledBackId)).isEmpty();
        var transfer = postingService.transfer(sourceId, destinationId, BigDecimal.ONE, "retry");
        postingService.transfer(sourceId, destinationId, BigDecimal.ONE, "retry");
        assertThat(auditLog.recentEvents(transfer.getId())).singleElement()
                .extracting(AuditEvent::getAction).isEqualTo("TRANSFER");
    }

    @Test
    @SuppressWarnings("unchecked")
    void kafkaFailurePreservesPendingEventsAndRecoveryPublishesBothTopics() throws Exception {
        UUID customerId = UUID.randomUUID();
        when(customerLookup.exists(customerId)).thenReturn(true);
        UUID accountId = accountService.createAccount(customerId, AccountType.CURRENT).getId();
        var deposit = postingService.deposit(accountId, BigDecimal.TEN, "fund");
        var auditEvent = auditLog.recentEvents(deposit.getId()).getFirst();
        KafkaTemplate<String, String> kafkaTemplate = mock(KafkaTemplate.class);
        var kafkaPublisher = new KafkaPublisher(kafkaTemplate);
        var relay = new KafkaOutboxRelay(kafkaPublisher, transactionOutbox);
        var auditRelay = new AuditRelay(kafkaPublisher, auditLog, objectMapper);
        when(kafkaTemplate.send(anyString(), anyString(), anyString()))
                .thenReturn(CompletableFuture.failedFuture(new IllegalStateException("offline")));
        assertThatThrownBy(relay::publishPostings).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(auditRelay::publishAuditEvents).isInstanceOf(IllegalStateException.class);

        var messages = new HashMap<String, String>();
        when(kafkaTemplate.send(anyString(), anyString(), anyString())).thenAnswer(invocation -> {
            messages.put(invocation.getArgument(0) + "/" + invocation.getArgument(1), invocation.getArgument(2));
            return CompletableFuture.<SendResult<String, String>>completedFuture(null);
        });
        relay.publishPostings();
        auditRelay.publishAuditEvents();
        String receipt = messages.get("banking.postings.v1/" + deposit.getId());
        assertThat(receipt).contains("10.00", "DEPOSIT").doesNotContain("actor", "ownerSubject");
        String audit = messages.get("banking.audit.v1/" + auditEvent.getEventId());
        assertThat(objectMapper.readTree(audit).path("resourceId").asText()).isEqualTo(deposit.getId().toString());
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM audit_log WHERE published_at IS NULL",
                Integer.class)).isZero();
    }
}

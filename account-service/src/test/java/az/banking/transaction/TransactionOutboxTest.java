package az.banking.transaction;

import az.banking.account.enums.AccountType;
import az.banking.account.posting.service.PostingService;
import az.banking.account.service.AccountService;
import az.banking.customer.CustomerLookup;
import az.banking.outbox.TransactionOutbox;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.util.UUID;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.when;

@SpringBootTest(properties = "spring.datasource.url=jdbc:h2:mem:outbox;MODE=PostgreSQL")
class TransactionOutboxTest {
    @Autowired TransactionOutbox transactionOutbox;
    @Autowired PostingService postingService;
    @Autowired AccountService accountService;
    @MockitoBean CustomerLookup customerLookup;
    @Autowired TransactionTemplate transactionTemplate;
    @Autowired JdbcTemplate jdbcTemplate;

    @Test
    void rollsBackWithBalanceAndKeepsEventUntilAcknowledged() {
        UUID customerId = UUID.randomUUID();
        when(customerLookup.exists(customerId)).thenReturn(true);
        var account = accountService.createAccount(customerId, AccountType.CURRENT);
        transactionTemplate.executeWithoutResult(status -> {
            postingService.deposit(account.getId(), BigDecimal.TEN, "rollback");
            assertThat(pendingCount()).isOne();
            status.setRollbackOnly();
        });
        assertThat(pendingCount()).isZero();
        var deposit = postingService.deposit(account.getId(), BigDecimal.TEN, "success");
        assertThatThrownBy(() -> transactionOutbox.publishNext((transactionId, payload) -> {
            throw new IllegalStateException("Kafka unavailable");
        })).isInstanceOf(IllegalStateException.class).hasMessage("Kafka unavailable");
        assertThat(pendingCount()).isOne();
        assertThat(transactionOutbox.publishNext((transactionId, payload) -> {
            assertThat(transactionId).isEqualTo(deposit.getId());
            assertThat(payload).contains("DEPOSIT", "10.00", "AZN", "createdAt", transactionId.toString());
        })).isTrue();
        assertThat(pendingCount()).isZero();
    }

    private int pendingCount() {
        return jdbcTemplate.queryForObject("SELECT COUNT(*) FROM transaction_outbox", Integer.class);
    }
}

package az.banking.transaction;

import az.banking.account.enums.AccountType;
import az.banking.account.service.AccountService;
import az.banking.customer.CustomerLookup;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.util.UUID;
import java.util.concurrent.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = "spring.datasource.url=${TEST_DB_URL:jdbc:h2:mem:payments;MODE=PostgreSQL}")
@AutoConfigureMockMvc
class TransactionTest {
    @Autowired MockMvc mockMvc;
    @Autowired JdbcTemplate jdbcTemplate;
    @Autowired AccountService accountService;
    @MockitoBean CustomerLookup customerLookup;
    UUID sourceAccountId;
    UUID destinationAccountId;

    private int countPostings(UUID accountId) {
        return jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM account_transactions WHERE account_id = ? OR destination_account_id = ?
                """, Integer.class, accountId, accountId);
    }

    @BeforeEach
    void setUpAccounts() throws Exception {
        UUID customerId = UUID.randomUUID();
        when(customerLookup.exists(customerId)).thenReturn(true);
        sourceAccountId = accountService.createAccount(customerId, AccountType.CURRENT).getId();
        destinationAccountId = accountService.createAccount(customerId, AccountType.SAVINGS).getId();
        submitBalanceChange("deposit", "100", "fund").andExpect(status().isOk());
    }

    ResultActions submitBalanceChange(String operation, String amount, String idempotencyKey) throws Exception {
        return mockMvc.perform(post("/internal/postings/" + operation)
                .with(user("demo").roles("ADMIN")).header("Idempotency-Key", idempotencyKey)
                .contentType(APPLICATION_JSON).content("""
                        {"accountId":"%s","amount":%s}
                        """.formatted(sourceAccountId, amount)));
    }

    ResultActions submitTransfer(UUID recipientAccountId) throws Exception {
        return mockMvc.perform(post("/internal/postings/transfer")
                .with(user("demo").roles("ADMIN")).header("Idempotency-Key", "send")
                .contentType(APPLICATION_JSON).content("""
                        {"sourceAccountId":"%s","destinationAccountId":"%s","amount":25}
                        """.formatted(sourceAccountId, recipientAccountId)));
    }

    @Test
    void queuesOnlyCommittedTransactionsAndIgnoresRetries() throws Exception {
        submitTransfer(destinationAccountId).andExpect(status().isOk());
        submitTransfer(destinationAccountId).andExpect(status().isOk());
        submitBalanceChange("withdraw", "20", "withdraw").andExpect(status().isOk());
        submitBalanceChange("withdraw", "1000", "rejected").andExpect(status().isConflict());
        var pendingEvents = jdbcTemplate.queryForList("""
                SELECT payload FROM transaction_outbox o JOIN account_transactions t ON o.transaction_id = t.id
                WHERE t.account_id = ?
                """, String.class, sourceAccountId);
        assertThat(pendingEvents).hasSize(3);
        assertThat(pendingEvents).anyMatch(payload -> payload.contains("TRANSFER") && payload.contains("25.00"));
        assertThat(pendingEvents).allMatch(payload -> !payload.contains("requestKey") && !payload.contains("ownerSubject"));
    }

    @Test
    void rejectsInvalidChangesWithoutWritingHistory() throws Exception {
        for (String amount : new String[]{"0", "-1", "1.001", "100000000000000000"}) {
            submitBalanceChange("deposit", amount, "bad").andExpect(status().isBadRequest());
        }
        submitBalanceChange("withdraw", "30", "cash").andExpect(status().isOk());
        submitBalanceChange("withdraw", "71", "more").andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.code").value("INSUFFICIENT_BALANCE"))
                .andExpect(jsonPath("$.message").value("Insufficient account balance"));
        submitBalanceChange("withdraw", "31", "cash").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("IDEMPOTENCY_CONFLICT"));
        assertThat(accountService.getAccount(sourceAccountId).getBalance()).isEqualByComparingTo("70");
        assertThat(countPostings(sourceAccountId)).isEqualTo(2);
    }

    @Test
    void transferIsAtomicAndRetryReturnsSameId() throws Exception {
        submitTransfer(sourceAccountId).andExpect(status().isBadRequest());
        accountService.freezeAccount(destinationAccountId);
        submitTransfer(destinationAccountId).andExpect(status().isConflict());
        assertThat(accountService.getAccount(sourceAccountId).getBalance()).isEqualByComparingTo("100");
        assertThat(countPostings(destinationAccountId)).isEqualTo(0);
        accountService.unfreezeAccount(destinationAccountId);
        submitTransfer(destinationAccountId).andExpect(status().isOk());
        String transactionId = JsonPath.read(submitTransfer(destinationAccountId).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(), "$.id");
        assertThat(transactionId).isNotBlank();
        assertThat(countPostings(destinationAccountId)).isOne();
        assertThat(countPostings(sourceAccountId)).isEqualTo(2);
        assertThat(accountService.getAccount(sourceAccountId).getBalance()).isEqualByComparingTo("75");
        assertThat(accountService.getAccount(destinationAccountId).getBalance()).isEqualByComparingTo("25");
    }

    @Test
    void simultaneousRetriesPostOneTransfer() throws Exception {
        CyclicBarrier start = new CyclicBarrier(2);
        Callable<String> send = () -> {
            start.await(5, TimeUnit.SECONDS);
            return JsonPath.read(submitTransfer(destinationAccountId).andExpect(status().isOk())
                    .andReturn().getResponse().getContentAsString(), "$.id");
        };
        try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
            Future<String> first = pool.submit(send);
            Future<String> second = pool.submit(send);
            assertThat(first.get(10, TimeUnit.SECONDS)).isNotBlank().isEqualTo(second.get(10, TimeUnit.SECONDS));
        }
        assertThat(accountService.getAccount(sourceAccountId).getBalance()).isEqualByComparingTo("75");
        assertThat(accountService.getAccount(destinationAccountId).getBalance()).isEqualByComparingTo("25");
        assertThat(countPostings(destinationAccountId)).isEqualTo(1);
    }

    @Test
    void concurrentWithdrawalsCannotOverdraw() throws Exception {
        CyclicBarrier start = new CyclicBarrier(2);
        Callable<Integer> withdraw = () -> {
            start.await(5, TimeUnit.SECONDS);
            return submitBalanceChange("withdraw", "80", UUID.randomUUID().toString()).andReturn().getResponse().getStatus();
        };
        try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
            Future<Integer> first = pool.submit(withdraw);
            Future<Integer> second = pool.submit(withdraw);
            assertThat(java.util.List.of(first.get(10, TimeUnit.SECONDS), second.get(10, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(200, 409);
        }
        assertThat(accountService.getAccount(sourceAccountId).getBalance()).isEqualByComparingTo("20");
    }

    @Test
    void preventsNonOwnersFromMovingMoney() throws Exception {
        when(customerLookup.exists(accountService.getAccount(sourceAccountId).getCustomerId())).thenReturn(false);
        mockMvc.perform(post("/internal/postings/transfer").with(user("other").roles("CUSTOMER"))
                        .header("Idempotency-Key", "denied").contentType(APPLICATION_JSON).content("""
                                {"sourceAccountId":"%s","destinationAccountId":"%s","amount":25}
                                """.formatted(sourceAccountId, destinationAccountId)))
                .andExpect(status().isForbidden());
        assertThat(countPostings(destinationAccountId)).isZero();
    }

    @Test
    void reportsMissingIdempotencyKey() throws Exception {
        mockMvc.perform(post("/internal/postings/deposit")
                .with(user("demo").roles("ADMIN")).contentType(APPLICATION_JSON)
                        .content("{\"accountId\":\"" + sourceAccountId + "\",\"amount\":10}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MISSING_HEADER"))
                .andExpect(jsonPath("$.message").value("Idempotency-Key is required"));
    }
}

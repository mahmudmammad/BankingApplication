package az.banking.account.service;

import az.banking.account.enums.AccountStatus;
import az.banking.account.enums.AccountType;
import az.banking.account.model.Account;
import az.banking.customer.CustomerLookup;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@SpringBootTest(properties = "spring.datasource.url=${TEST_DB_URL}")
@EnabledIfEnvironmentVariable(named = "TEST_DB_URL", matches = "jdbc:postgresql:.*")
@Transactional
class AccountPersistenceTest {
    @Autowired AccountService accountService;
    @MockitoBean CustomerLookup customerLookup;
    @Autowired EntityManager entityManager;

    @Test
    void persistsStatusAndScopesAccountsToOwner() {
        UUID customerId = UUID.randomUUID();
        when(customerLookup.exists(customerId)).thenReturn(true);
        UUID otherCustomerId = UUID.randomUUID();
        when(customerLookup.exists(otherCustomerId)).thenReturn(true);
        Account currentAccount = accountService.createAccount(customerId, AccountType.CURRENT);
        Account savingsAccount = accountService.createAccount(customerId, AccountType.SAVINGS);
        accountService.createAccount(otherCustomerId, AccountType.CURRENT);
        assertThat(currentAccount.getAccountNumber()).isNotEqualTo(savingsAccount.getAccountNumber());
        accountService.freezeAccount(currentAccount.getId());
        entityManager.flush();
        entityManager.clear();

        assertThat(accountService.getAccount(currentAccount.getId()).getStatus()).isEqualTo(AccountStatus.FROZEN);
        assertThat(accountService.listAccounts(customerId)).extracting("id")
                .containsExactlyInAnyOrder(currentAccount.getId(), savingsAccount.getId());
    }
}

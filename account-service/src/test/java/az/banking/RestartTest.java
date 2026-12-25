package az.banking;

import az.banking.account.enums.AccountType;
import az.banking.account.posting.repository.PostingRepository;
import az.banking.account.posting.service.PostingService;
import az.banking.account.service.AccountService;
import az.banking.customer.CustomerLookup;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

class RestartTest {
    @Test
    void reloadsCommittedDataAfterClosingApplication(@TempDir Path dir) {
        String url = System.getenv().getOrDefault("TEST_DB_URL", "jdbc:h2:file:" + dir.resolve("bank") + ";MODE=PostgreSQL");
        var app = new WebApplicationContextRunner()
                .withInitializer(new ConfigDataApplicationContextInitializer())
                .withPropertyValues("spring.datasource.url=" + url)
                .withUserConfiguration(AccountApplication.class)
                .withBean("testCustomerLookup", CustomerLookup.class, () -> customerId -> true,
                        definition -> definition.setPrimary(true));
        var accountId = new AtomicReference<UUID>();
        var customerId = new AtomicReference<UUID>();

        app.run(context -> {
            customerId.set(UUID.randomUUID());
            accountId.set(context.getBean(AccountService.class).createAccount(customerId.get(), AccountType.CURRENT).getId());
            context.getBean(PostingService.class).deposit(accountId.get(), BigDecimal.TEN, "deposit");
        });
        app.run(context -> {
            var account = context.getBean(AccountService.class).getAccount(accountId.get());
            assertThat(account.getCustomerId()).isEqualTo(customerId.get());
            assertThat(account.getBalance()).isEqualByComparingTo("10");
            assertThat(context.getBean(PostingRepository.class).findByAccountIdAndRequestKey(accountId.get(), "deposit")).isPresent();
        });
    }
}

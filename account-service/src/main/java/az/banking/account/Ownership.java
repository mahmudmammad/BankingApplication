package az.banking.account;

import az.banking.account.repository.AccountRepository;
import az.banking.customer.CustomerLookup;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;

import java.util.UUID;

@Component
@RequiredArgsConstructor
public class Ownership {
    private final AccountRepository accountRepository;
    private final CustomerLookup customerLookup;

    public boolean canAccessAccount(UUID accountId) {
        try {
            return accountRepository.findById(accountId)
                    .map(account -> customerLookup.exists(account.getCustomerId()))
                    .orElse(false);
        } catch (HttpClientErrorException.Forbidden denied) {
            return false;
        }
    }
}

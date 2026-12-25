package az.banking.account.controller;

import az.banking.account.enums.AccountType;
import az.banking.account.model.Account;
import az.banking.account.repository.AccountRepository;
import az.banking.account.service.AccountService;
import az.banking.audit.AuditLog;
import az.banking.customer.CustomerLookup;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.mockito.Mockito.*;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@AutoConfigureMockMvc(addFilters = false)
@WithMockUser(roles = "ADMIN")
@WebMvcTest(AccountController.class)
@Import(AccountService.class)
class AccountControllerTest {
    @Autowired MockMvc mockMvc;
    @MockitoBean AuditLog auditLog;
    @MockitoBean AccountRepository accountRepository;
    @MockitoBean CustomerLookup customerLookup;

    private final UUID customerId = UUID.randomUUID();
    private final UUID accountId = UUID.randomUUID();
    private final String createAccountJson = """
            {"customerId":"%s","accountType":"CURRENT"}
            """.formatted(customerId);

    @Test
    void opensActiveAccountAtZero() throws Exception {
        when(customerLookup.exists(customerId)).thenReturn(true);
        when(accountRepository.saveAndFlush(any(Account.class))).thenAnswer(call -> {
            Account account = call.getArgument(0);
            ReflectionTestUtils.setField(account, "id", accountId);
            return account;
        });
        mockMvc.perform(post("/accounts").contentType(APPLICATION_JSON).content(createAccountJson))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "/accounts/" + accountId))
                .andExpect(jsonPath("$.customerId").value(customerId.toString()))
                .andExpect(jsonPath("$.accountType").value("CURRENT"))
                .andExpect(jsonPath("$.balance").value(0.0))
                .andExpect(jsonPath("$.currency").value("AZN"))
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.accountNumber").isNotEmpty());
    }

    @Test
    void rejectsUnknownCustomerAndInvalidInput() throws Exception {
        mockMvc.perform(post("/accounts").contentType(APPLICATION_JSON).content(createAccountJson))
                .andExpect(status().isNotFound());
        mockMvc.perform(post("/accounts").contentType(APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(accountRepository);
    }

    @Test
    void returnsOnlyTheRequestedCustomersAccounts() throws Exception {
        when(customerLookup.exists(customerId)).thenReturn(true);
        when(accountRepository.findAllByCustomerIdOrderByCreatedAtAsc(customerId)).thenReturn(List.of(
                new Account(customerId, AccountType.CURRENT), new Account(customerId, AccountType.SAVINGS)));
        mockMvc.perform(get("/customers/{id}/accounts", customerId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[1].accountType").value("SAVINGS"));
    }

    @Test
    void missingAccountReturnsNotFound() throws Exception {
        mockMvc.perform(get("/accounts/{id}", accountId)).andExpect(status().isNotFound());
    }

    @Test
    void freezesAndUnfreezesAnAccount() throws Exception {
        Account account = new Account(customerId, AccountType.SAVINGS);
        when(accountRepository.findLockedById(accountId)).thenReturn(Optional.of(account));
        when(accountRepository.findById(accountId)).thenReturn(Optional.of(account));
        mockMvc.perform(patch("/accounts/{id}/freeze", accountId)).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("FROZEN"));
        mockMvc.perform(patch("/accounts/{id}/freeze", accountId)).andExpect(status().isConflict());
        mockMvc.perform(get("/accounts/{id}", accountId)).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("FROZEN"));
        mockMvc.perform(patch("/accounts/{id}/unfreeze", accountId)).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACTIVE"));
        mockMvc.perform(patch("/accounts/{id}/unfreeze", accountId)).andExpect(status().isConflict());
    }
}

package az.banking.customer.controller;

import az.banking.audit.AuditLog;
import az.banking.customer.model.Customer;
import az.banking.customer.repository.CustomerRepository;
import az.banking.customer.service.CustomerService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.Optional;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@AutoConfigureMockMvc(addFilters = false)
@WithMockUser(roles = "ADMIN")
@WebMvcTest(CustomerController.class)
@Import(CustomerService.class)
class CustomerControllerTest {
    @MockitoBean CustomerRepository customerRepository;
    @Autowired MockMvc mockMvc;
    @MockitoBean AuditLog auditLog;
    @Autowired ObjectMapper objectMapper;

    @Test
    void createsAndRetrievesCustomer() throws Exception {
        UUID id = UUID.randomUUID();
        when(customerRepository.saveAndFlush(any(Customer.class))).thenAnswer(call -> {
            Customer saved = call.getArgument(0);
            ReflectionTestUtils.setField(saved, "id", id);
            return saved;
        });

        MvcResult result = mockMvc.perform(post("/customers").principal(() -> "ayla").contentType(APPLICATION_JSON)
                        .content("{\"displayName\":\"Ayla\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.displayName").value("Ayla"))
                .andReturn();
        MockHttpServletResponse response = result.getResponse();
        Customer customer = objectMapper.readValue(response.getContentAsString(), Customer.class);

        when(customerRepository.findById(id)).thenReturn(Optional.of(customer));
        header().string("Location", "/customers/" + customer.getId()).match(result);
        mockMvc.perform(get("/customers/{id}", customer.getId()))
                .andExpect(status().isOk())
                .andExpect(content().json(response.getContentAsString()));
    }

    @Test
    void rejectsBlankName() throws Exception {
        mockMvc.perform(post("/customers").principal(() -> "ayla").contentType(APPLICATION_JSON)
                        .content("{\"displayName\":\"  \"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.message").value(Matchers.containsString("displayName")));
    }

    @Test
    void unknownCustomerReturnsNotFound() throws Exception {
        mockMvc.perform(get("/customers/{id}", UUID.randomUUID()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("CUSTOMER_NOT_FOUND"));
    }

    @Test
    void handlesInvalidInput() throws Exception {
        mockMvc.perform(get("/customers/bad-id"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("TYPE_MISMATCH"));
        mockMvc.perform(post("/customers").principal(() -> "ayla").contentType(APPLICATION_JSON).content("{"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST_BODY"));
    }

    @Test
    void preservesAllowedMethodsForUnsupportedRequests() throws Exception {
        mockMvc.perform(delete("/customers/{id}", UUID.randomUUID()))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(header().string("Allow", Matchers.containsString("GET")))
                .andExpect(jsonPath("$.code").value("METHOD_NOT_ALLOWED"));
    }

    @Test
    void hidesUnexpectedFailureDetails() throws Exception {
        UUID id = UUID.randomUUID();
        when(customerRepository.findById(id)).thenThrow(new IllegalStateException("private details"));
        mockMvc.perform(get("/customers/{id}", id))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value("INTERNAL_SERVER_ERROR"))
                .andExpect(jsonPath("$.message").value("An unexpected error occurred"));
    }
}

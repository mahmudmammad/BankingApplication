package az.banking.customer;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = "spring.datasource.url=jdbc:h2:mem:profiles;MODE=PostgreSQL")
@AutoConfigureMockMvc
class CustomerOwnershipTest {
    @Autowired MockMvc mockMvc;

    @Test
    void getCurrentCustomerReturnsOnlyTheAuthenticatedUsersProfile() throws Exception {
        var profileOwner = user("leyla").roles("CUSTOMER");
        var createdProfile = mockMvc.perform(post("/customers").with(profileOwner).contentType(APPLICATION_JSON)
                        .content("{\"displayName\":\"Leyla\"}"))
                .andExpect(status().isCreated()).andReturn().getResponse();

        mockMvc.perform(get("/customers/me")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/customers/me").with(user("other").roles("CUSTOMER")))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/customers/me").with(profileOwner))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").isNotEmpty())
                .andExpect(jsonPath("$.ownerSubject").doesNotExist())
                .andExpect(content().json(createdProfile.getContentAsString()));
    }

    @Test
    void onlyTheAuthenticatedOwnerAndAdministratorsCanReadAProfile() throws Exception {
        var owner = user("ayla").roles("CUSTOMER");
        var response = mockMvc.perform(post("/customers").with(owner).contentType(APPLICATION_JSON)
                        .content("{\"displayName\":\"Ayla\"}"))
                .andExpect(status().isCreated()).andReturn().getResponse();
        String profilePath = response.getHeader("Location");
        mockMvc.perform(get(profilePath)).andExpect(status().isUnauthorized());
        mockMvc.perform(get(profilePath).with(user("murad").roles("CUSTOMER"))).andExpect(status().isForbidden());
        mockMvc.perform(get(profilePath).with(owner)).andExpect(status().isOk());
        mockMvc.perform(get(profilePath).with(user("operator").roles("ADMIN"))).andExpect(status().isOk());
    }
}

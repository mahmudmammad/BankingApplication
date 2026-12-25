package az.audit;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.file.Path;
import java.util.UUID;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = "spring.kafka.listener.auto-startup=false")
@AutoConfigureMockMvc
class AuditControllerTest {
    @TempDir static Path archiveDirectory;
    @Autowired MockMvc mockMvc;
    @Autowired AuditArchive auditArchive;

    @DynamicPropertySource
    static void configureArchive(DynamicPropertyRegistry registry) {
        registry.add("audit.directory", archiveDirectory::toString);
    }

    @Test
    void onlyAdministratorsCanReadTheFilteredArchive() throws Exception {
        UUID resourceId = UUID.randomUUID();
        storeEvent(resourceId, "2026-01-01T00:00:00Z");
        storeEvent(UUID.randomUUID(), "2026-01-02T00:00:00Z");
        storeEvent(resourceId, "2026-01-03T00:00:00Z");

        mockMvc.perform(get("/api/audit")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/audit").with(user("customer").roles("CUSTOMER")))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/audit").param("resourceId", resourceId.toString())
                        .with(user("operator").roles("ADMIN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].occurredAt").value("2026-01-03T00:00:00Z"));
    }

    private void storeEvent(UUID resourceId, String occurredAt) throws Exception {
        auditArchive.archive("""
                {"eventId":"%s","resourceId":"%s","occurredAt":"%s"}
                """.formatted(UUID.randomUUID(), resourceId, occurredAt));
    }
}

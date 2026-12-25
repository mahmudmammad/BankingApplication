package az.audit;

import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.util.List;
import java.util.UUID;

@RestController
class AuditController {
    private final AuditArchive auditArchive;

    AuditController(AuditArchive auditArchive) {
        this.auditArchive = auditArchive;
    }

    @GetMapping("/api/audit")
    @PreAuthorize("hasRole('ADMIN')")
    public List<JsonNode> recentEvents(@RequestParam(required = false) UUID resourceId) throws IOException {
        return auditArchive.recentEvents(resourceId);
    }
}

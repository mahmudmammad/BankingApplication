package az.banking.audit;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

@Service
@RequiredArgsConstructor
public class AuditLog {
    private final JdbcTemplate jdbcTemplate;

    private static final RowMapper<AuditEvent> EVENT_MAPPER = (resultSet, rowNumber) -> new AuditEvent(
            resultSet.getObject("event_id", UUID.class),
            resultSet.getTimestamp("occurred_at").toInstant(),
            resultSet.getString("actor"),
            resultSet.getString("action"),
            resultSet.getObject("resource_id", UUID.class),
            resultSet.getString("outcome"));

    public void success(AuditAction action, UUID resourceId) {
        append(currentActor(), action, resourceId, "SUCCESS");
    }

    public void authenticated(String actor, AuditAction action) {
        append(actor, action, null, "SUCCESS");
    }

    void failure(AuditAction action, UUID resourceId, int httpStatus) {
        String outcome = httpStatus == 403 ? "DENIED" : "FAILED";
        String actor = action == AuditAction.LOGIN || action == AuditAction.REGISTER ? "anonymous" : currentActor();
        append(actor, action, resourceId, outcome);
    }

    private String currentActor() {
        var authentication = SecurityContextHolder.getContext().getAuthentication();
        return authentication == null ? "system" : authentication.getName();
    }

    private void append(String actor, AuditAction action, UUID resourceId, String outcome) {
        jdbcTemplate.update("""
                INSERT INTO audit_log (event_id, actor, action, resource_id, outcome)
                VALUES (?, ?, ?, ?, ?)
                """, UUID.randomUUID(), actor, action.name(), resourceId, outcome);
    }

    @Transactional
    public boolean publishNext(Consumer<AuditEvent> publisher) {
        var pendingEvents = jdbcTemplate.query("""
                SELECT * FROM audit_log WHERE published_at IS NULL
                ORDER BY occurred_at, event_id LIMIT 1 FOR UPDATE SKIP LOCKED
                """, EVENT_MAPPER);
        if (pendingEvents.isEmpty()) {
            return false;
        }
        AuditEvent auditEvent = pendingEvents.getFirst();
        publisher.accept(auditEvent);
        jdbcTemplate.update("UPDATE audit_log SET published_at = CURRENT_TIMESTAMP WHERE event_id = ?",
                auditEvent.getEventId());
        return true;
    }

    List<AuditEvent> recentEvents(UUID resourceId) {
        if (resourceId == null) {
            return jdbcTemplate.query("SELECT * FROM audit_log ORDER BY occurred_at DESC LIMIT 100", EVENT_MAPPER);
        }
        return jdbcTemplate.query("""
                SELECT * FROM audit_log WHERE resource_id = ? ORDER BY occurred_at DESC LIMIT 100
                """, EVENT_MAPPER, resourceId);
    }
}

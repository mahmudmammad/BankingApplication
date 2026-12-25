package az.banking.audit;

import lombok.Value;

import java.time.Instant;
import java.util.UUID;

@Value
public class AuditEvent {
    UUID eventId;
    Instant occurredAt;
    String actor;
    String action;
    UUID resourceId;
    String outcome;
}

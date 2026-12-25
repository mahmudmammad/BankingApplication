package az.banking.outbox.kafka;

import az.banking.audit.AuditEvent;
import az.banking.audit.AuditLog;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@Profile("kafka")
@RequiredArgsConstructor
public class AuditRelay {
    private final KafkaPublisher kafkaPublisher;
    private final AuditLog auditLog;
    private final ObjectMapper objectMapper;

    @Scheduled(fixedDelayString = "${banking.outbox.delay-ms:2000}")
    public void publishAuditEvents() {
        kafkaPublisher.publishBatch(() -> auditLog.publishNext(this::publishAuditEvent));
    }

    private void publishAuditEvent(AuditEvent auditEvent) {
        try {
            String payload = objectMapper.writeValueAsString(auditEvent);
            kafkaPublisher.sendAndAwaitAcknowledgement(KafkaTopics.AUDIT, auditEvent.getEventId(), payload);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Cannot serialize audit event", exception);
        }
    }
}

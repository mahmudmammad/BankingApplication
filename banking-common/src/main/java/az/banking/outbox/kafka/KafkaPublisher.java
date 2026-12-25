package az.banking.outbox.kafka;

import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.BooleanSupplier;

@Component
@Profile("kafka")
@RequiredArgsConstructor
public class KafkaPublisher {
    private static final int BATCH_SIZE = 50;
    private final KafkaTemplate<String, String> kafkaTemplate;

    public void publishBatch(BooleanSupplier publishNext) {
        for (int publishedCount = 0; publishedCount < BATCH_SIZE; publishedCount++) {
            if (!publishNext.getAsBoolean()) {
                return;
            }
        }
    }

    public void sendAndAwaitAcknowledgement(String topic, UUID eventId, String payload) {
        try {
            kafkaTemplate.send(topic, eventId.toString(), payload).get(15, TimeUnit.SECONDS);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted publishing " + eventId, exception);
        } catch (ExecutionException | TimeoutException exception) {
            throw new IllegalStateException("Kafka did not acknowledge " + eventId, exception);
        }
    }
}

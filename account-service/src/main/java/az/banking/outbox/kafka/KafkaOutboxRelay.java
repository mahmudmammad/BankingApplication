package az.banking.outbox.kafka;

import az.banking.outbox.TransactionOutbox;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@Profile("kafka")
@RequiredArgsConstructor
public class KafkaOutboxRelay {
    private final KafkaPublisher kafkaPublisher;
    private final TransactionOutbox transactionOutbox;

    @Scheduled(fixedDelayString = "${banking.outbox.delay-ms:2000}")
    public void publishPostings() {
        kafkaPublisher.publishBatch(() -> transactionOutbox.publishNext((postingId, payload) ->
                kafkaPublisher.sendAndAwaitAcknowledgement(KafkaTopics.POSTINGS, postingId, payload)));
    }
}

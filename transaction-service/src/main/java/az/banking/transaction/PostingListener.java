package az.banking.transaction;

import az.banking.outbox.kafka.KafkaPublisher;
import az.banking.outbox.kafka.KafkaTopics;
import az.banking.transaction.dto.TransactionResponse;
import az.banking.transaction.repository.TransactionHistory;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Profile;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.stereotype.Component;
import org.springframework.util.backoff.FixedBackOff;

@Component
@Profile("kafka")
@RequiredArgsConstructor
public class PostingListener {
    private final TransactionHistory transactionHistory;
    private final ObjectMapper objectMapper;
    private final KafkaPublisher kafkaPublisher;

    @KafkaListener(topics = KafkaTopics.POSTINGS)
    public void acceptPosting(String payload) throws JsonProcessingException {
        var transaction = objectMapper.readValue(payload, TransactionResponse.class);
        transactionHistory.store(transaction);
        var receipt = new TransactionCompletedEvent(transaction);
        kafkaPublisher.sendAndAwaitAcknowledgement(KafkaTopics.TRANSACTIONS,
                transaction.getId(), objectMapper.writeValueAsString(receipt));
    }

    @Bean
    DefaultErrorHandler kafkaErrorHandler(KafkaTemplate<String, String> kafkaTemplate) {
        var recoverer = new DeadLetterPublishingRecoverer(kafkaTemplate);
        recoverer.setFailIfSendResultIsError(true);
        return new DefaultErrorHandler(recoverer, new FixedBackOff(3000L, 3));
    }
}

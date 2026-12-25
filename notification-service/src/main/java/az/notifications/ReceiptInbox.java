package az.notifications;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
class ReceiptInbox {
    private final ReceiptRepository receiptRepository;
    private final ObjectMapper objectMapper;

    void storeReceipt(String payload) {
        TransactionCompletedEvent transactionEvent;
        try {
            transactionEvent = objectMapper.readerFor(TransactionCompletedEvent.class)
                    .with(DeserializationFeature.FAIL_ON_NUMBERS_FOR_ENUMS).readValue(payload);
        } catch (JsonProcessingException exception) {
            throw new IllegalArgumentException("Malformed transaction event", exception);
        }
        if (transactionEvent == null || !transactionEvent.isValid()) {
            throw new IllegalArgumentException("Invalid transaction receipt fields");
        }
        receiptRepository.insertIfAbsent(Receipt.from(transactionEvent));
    }
}

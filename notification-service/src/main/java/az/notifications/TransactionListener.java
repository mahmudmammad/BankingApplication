package az.notifications;

import lombok.RequiredArgsConstructor;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
class TransactionListener {
    private final ReceiptInbox receiptInbox;

    @KafkaListener(topics = "banking.transactions.completed.v1")
    public void receiveTransaction(String payload) {
        receiptInbox.storeReceipt(payload);
    }
}

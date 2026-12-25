package az.banking.outbox;

import java.util.UUID;

@FunctionalInterface
public interface TransactionEventPublisher {
    void publish(UUID transactionId, String payload);
}

package az.notifications;

import lombok.Value;

import java.util.UUID;

@Value
class Receipt {
    UUID transactionId;
    String subject;
    String body;
    int attempts;

    static Receipt from(TransactionCompletedEvent event) {
        String subject = "Banking demo | %s completed | %s".formatted(event.getType(), event.getTransactionId());
        String body = """
                Your %s completed successfully.
                Amount: %s %s
                Completed at: %s
                Transaction ID: %s
                """.formatted(event.getType(), event.getAmount().toPlainString(), event.getCurrency(),
                event.getCompletedAt(), event.getTransactionId());
        return new Receipt(event.getTransactionId(), subject, body, 0);
    }
}

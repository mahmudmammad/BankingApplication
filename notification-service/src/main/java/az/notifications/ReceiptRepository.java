package az.notifications;

import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Repository
@RequiredArgsConstructor
class ReceiptRepository {
    private final JdbcTemplate jdbcTemplate;

    void insertIfAbsent(Receipt receipt) {
        try {
            jdbcTemplate.update("INSERT INTO receipts (transaction_id, subject, body) VALUES (?, ?, ?)",
                    receipt.getTransactionId(), receipt.getSubject(), receipt.getBody());
        } catch (DuplicateKeyException duplicate) {
            // A replay must preserve the original receipt and its delivery status.
        }
    }

    List<Receipt> findDueReceipts() {
        return jdbcTemplate.query("""
                SELECT transaction_id, subject, body, attempts FROM receipts
                WHERE sent_at IS NULL AND next_attempt_at <= CURRENT_TIMESTAMP
                ORDER BY next_attempt_at LIMIT 20
                """, (resultSet, rowNumber) -> new Receipt(
                resultSet.getObject("transaction_id", UUID.class),
                resultSet.getString("subject"),
                resultSet.getString("body"),
                resultSet.getInt("attempts")));
    }

    boolean claimDelivery(Receipt receipt) {
        return jdbcTemplate.update("""
                UPDATE receipts SET attempts = attempts + 1, next_attempt_at = ?
                WHERE transaction_id = ? AND attempts = ? AND sent_at IS NULL
                  AND next_attempt_at <= CURRENT_TIMESTAMP
                """, Instant.now().plusSeconds(60), receipt.getTransactionId(), receipt.getAttempts()) == 1;
    }

    void scheduleRetry(UUID transactionId, Instant retryAt) {
        jdbcTemplate.update("""
                UPDATE receipts SET next_attempt_at = ?
                WHERE transaction_id = ? AND sent_at IS NULL
                """, retryAt, transactionId);
    }

    void markSent(UUID transactionId) {
        jdbcTemplate.update("UPDATE receipts SET sent_at = CURRENT_TIMESTAMP WHERE transaction_id = ?", transactionId);
    }
}

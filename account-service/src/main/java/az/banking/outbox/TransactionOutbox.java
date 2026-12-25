package az.banking.outbox;

import az.banking.account.posting.PostingMapper;
import az.banking.account.posting.model.Posting;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
@RequiredArgsConstructor
public class TransactionOutbox {
    private final JdbcTemplate jdbcTemplate;
    private final ObjectMapper objectMapper;

    @Transactional(propagation = Propagation.MANDATORY)
    public void enqueue(Posting posting) {
        try {
            String payload = objectMapper.writeValueAsString(PostingMapper.toResponse(posting));
            jdbcTemplate.update("INSERT INTO transaction_outbox (transaction_id, payload) VALUES (?, ?)",
                    posting.getId(), payload);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Cannot serialize posting", exception);
        }
    }

    @Transactional
    public boolean publishNext(TransactionEventPublisher transactionEventPublisher) {
        var pendingEvents = jdbcTemplate.query("""
                SELECT transaction_id, payload FROM transaction_outbox
                ORDER BY queued_at, transaction_id LIMIT 1 FOR UPDATE SKIP LOCKED
                """, (resultSet, rowNumber) -> new PendingEvent(
                resultSet.getObject("transaction_id", UUID.class), resultSet.getString("payload")));
        if (pendingEvents.isEmpty()) {
            return false;
        }
        PendingEvent pendingEvent = pendingEvents.getFirst();
        transactionEventPublisher.publish(pendingEvent.transactionId, pendingEvent.payload);
        jdbcTemplate.update("DELETE FROM transaction_outbox WHERE transaction_id = ?", pendingEvent.transactionId);
        return true;
    }

    @RequiredArgsConstructor
    private static final class PendingEvent {
        private final UUID transactionId;
        private final String payload;
    }
}

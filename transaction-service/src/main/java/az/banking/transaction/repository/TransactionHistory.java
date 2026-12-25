package az.banking.transaction.repository;

import az.banking.transaction.dto.TransactionResponse;
import az.banking.transaction.enums.TransactionType;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
@RequiredArgsConstructor
public class TransactionHistory {
    private static final RowMapper<TransactionResponse> TRANSACTION_MAPPER = (row, rowNumber) ->
            new TransactionResponse(row.getObject("id", UUID.class), TransactionType.valueOf(row.getString("type")),
                    row.getObject("account_id", UUID.class), row.getObject("destination_account_id", UUID.class),
                    row.getBigDecimal("amount"), row.getString("currency"), row.getTimestamp("created_at").toInstant());

    private final JdbcTemplate jdbcTemplate;

    // HTTP completion and Kafka recovery can race. The posting UUID identifies one immutable operation.
    public void store(TransactionResponse transaction) {
        try {
            jdbcTemplate.update("""
                    INSERT INTO transaction_history
                    (id, account_id, destination_account_id, type, amount, currency, created_at)
                    VALUES (?, ?, ?, ?, ?, ?, ?)
                    """, transaction.getId(), transaction.getAccountId(), transaction.getDestinationAccountId(),
                    transaction.getType().name(), transaction.getAmount(), transaction.getCurrency(),
                    Timestamp.from(transaction.getCreatedAt()));
        } catch (DuplicateKeyException replay) {
            // The other delivery already committed the same posting.
        }
    }

    public Optional<TransactionResponse> findById(UUID transactionId) {
        return jdbcTemplate.query("SELECT * FROM transaction_history WHERE id = ?", TRANSACTION_MAPPER, transactionId)
                .stream().findFirst();
    }

    public List<TransactionResponse> findByAccount(UUID accountId, int limit, long offset) {
        return jdbcTemplate.query("""
                SELECT * FROM transaction_history WHERE account_id = ? OR destination_account_id = ?
                ORDER BY created_at DESC, id LIMIT ? OFFSET ?
                """, TRANSACTION_MAPPER, accountId, accountId, limit, offset);
    }
}

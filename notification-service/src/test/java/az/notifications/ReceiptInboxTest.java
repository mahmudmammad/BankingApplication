package az.notifications;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabaseBuilder;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabaseType;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;

import java.util.ArrayList;

import static org.assertj.core.api.Assertions.*;

class ReceiptInboxTest {
    @Test
    void delayDoublesUntilFiveMinutes() {
        assertThat(ReceiptDeliveryService.retryDelay(0)).hasSeconds(5);
        assertThat(ReceiptDeliveryService.retryDelay(1)).hasSeconds(10);
        assertThat(ReceiptDeliveryService.retryDelay(50)).hasSeconds(300);
    }

    @Test
    void retriesFailedDeliveryAndIgnoresReplays() {
        var database = new EmbeddedDatabaseBuilder().generateUniqueName(true).setType(EmbeddedDatabaseType.H2)
                .addScript("classpath:schema.sql").build();
        try {
            JdbcTemplate jdbcTemplate = new JdbcTemplate(database);
            ReceiptRepository receiptRepository = new ReceiptRepository(jdbcTemplate);
            ReceiptInbox receiptInbox = new ReceiptInbox(receiptRepository, new ObjectMapper().findAndRegisterModules());
            TransactionListener transactionListener = new TransactionListener(receiptInbox);
            var deliveryAttempts = new ArrayList<SimpleMailMessage>();
            var receiptDeliveryService = new ReceiptDeliveryService(receiptRepository, messages -> {
                deliveryAttempts.add(messages[0]);
                if (deliveryAttempts.size() == 1) {
                    throw new MailSendException("offline");
                }
            }, org.mockito.Mockito.mock(MailpitClient.class));
            String payload = """
                    {"transactionId":"47c77bbe-7172-4e4c-a661-efb25aefb3e4","type":"TRANSFER",
                     "amount":25.00,"currency":"AZN","completedAt":"2026-12-24T00:00:00Z"}
                    """;
            assertThatThrownBy(() -> receiptInbox.storeReceipt("{}")).isInstanceOf(IllegalArgumentException.class);
            transactionListener.receiveTransaction(payload);
            transactionListener.receiveTransaction(payload);
            receiptDeliveryService.deliverPendingReceipts();
            assertThat(jdbcTemplate.queryForObject("SELECT attempts FROM receipts WHERE sent_at IS NULL",
                    Integer.class)).isEqualTo(1);
            jdbcTemplate.update("UPDATE receipts SET next_attempt_at = CURRENT_TIMESTAMP");
            receiptDeliveryService.deliverPendingReceipts();
            transactionListener.receiveTransaction(payload);
            receiptDeliveryService.deliverPendingReceipts();
            assertThat(deliveryAttempts).hasSize(2);
            SimpleMailMessage deliveredReceipt = deliveryAttempts.getLast();
            assertThat(deliveredReceipt.getText()).contains("25.00 AZN");
            assertThat(deliveredReceipt.getSubject()).contains("TRANSFER");
            assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM receipts WHERE sent_at IS NOT NULL",
                    Integer.class)).isOne();
        } finally {
            database.shutdown();
        }
    }

    @Test
    void reconcilesInterruptedDeliveryWithoutSendingAgain() {
        var database = new EmbeddedDatabaseBuilder().generateUniqueName(true).setType(EmbeddedDatabaseType.H2)
                .addScript("classpath:schema.sql").build();
        try {
            JdbcTemplate jdbcTemplate = new JdbcTemplate(database);
            ReceiptRepository receiptRepository = new ReceiptRepository(jdbcTemplate);
            Receipt receipt = new Receipt(java.util.UUID.randomUUID(), "subject", "body", 0);
            receiptRepository.insertIfAbsent(receipt);
            assertThat(receiptRepository.claimDelivery(receipt)).isTrue();
            assertThat(receiptRepository.claimDelivery(receipt)).isFalse();
            jdbcTemplate.update("UPDATE receipts SET next_attempt_at = CURRENT_TIMESTAMP");
            MailpitClient mailpitClient = org.mockito.Mockito.mock(MailpitClient.class);
            org.mockito.Mockito.when(mailpitClient.containsReceipt(receipt.getTransactionId())).thenReturn(true);
            new ReceiptDeliveryService(receiptRepository, messages -> fail("Duplicate delivery"), mailpitClient)
                    .deliverPendingReceipts();
            assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM receipts WHERE sent_at IS NOT NULL",
                    Integer.class)).isOne();
        } finally {
            database.shutdown();
        }
    }
}

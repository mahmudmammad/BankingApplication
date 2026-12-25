package az.notifications;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.mail.MailException;
import org.springframework.web.client.RestClientException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.MailSender;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;

@Slf4j
@Service
@RequiredArgsConstructor
class ReceiptDeliveryService {
    private static final Duration INITIAL_DELAY = Duration.ofSeconds(5);
    private static final Duration MAX_DELAY = Duration.ofMinutes(5);

    private final ReceiptRepository receiptRepository;
    private final MailSender mailSender;
    private final MailpitClient mailpitClient;

    @Scheduled(fixedDelay = 2000)
    public void deliverPendingReceipts() {
        receiptRepository.findDueReceipts().forEach(this::deliverReceipt);
    }

    private void deliverReceipt(Receipt receipt) {
        if (!receiptRepository.claimDelivery(receipt)) {
            return;
        }
        SimpleMailMessage mailMessage = new SimpleMailMessage();
        mailMessage.setFrom("bank@demo.test");
        mailMessage.setTo("receipts@demo.test");
        mailMessage.setSubject(receipt.getSubject());
        mailMessage.setText(receipt.getBody());

        try {
            // A previous process may have stopped after SMTP accepted the message.
            if (receipt.getAttempts() == 0 || !mailpitClient.containsReceipt(receipt.getTransactionId())) {
                mailSender.send(mailMessage);
            }
        } catch (MailException | RestClientException deliveryFailure) {
            Duration delay = retryDelay(receipt.getAttempts());
            receiptRepository.scheduleRetry(receipt.getTransactionId(), Instant.now().plus(delay));
            log.warn("Receipt {} will retry in {} seconds", receipt.getTransactionId(), delay.toSeconds());
            return;
        }
        receiptRepository.markSent(receipt.getTransactionId());
    }

    static Duration retryDelay(int attempts) {
        Duration delay = INITIAL_DELAY;
        for (int attempt = 0; attempt < attempts; attempt++) {
            delay = delay.multipliedBy(2);
            if (delay.compareTo(MAX_DELAY) >= 0) {
                return MAX_DELAY;
            }
        }
        return delay;
    }
}

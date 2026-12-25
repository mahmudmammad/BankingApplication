package az.banking;

import az.banking.outbox.kafka.KafkaPublisher;
import az.platform.ResourceSecurity;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Import;

@Import({ResourceSecurity.class, KafkaPublisher.class})
@SpringBootApplication(scanBasePackages = {"az.banking.transaction", "az.banking.common"})
public class TransactionApplication {
    public static void main(String[] args) {
        SpringApplication.run(TransactionApplication.class, args);
    }
}

package az.banking.outbox.kafka;

import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.scheduling.annotation.EnableScheduling;

@Configuration(proxyBeanMethods = false)
@Profile("kafka")
@EnableScheduling
public class KafkaTopics {
    public static final String POSTINGS = "banking.postings.v1";
    public static final String TRANSACTIONS = "banking.transactions.completed.v1";
    static final String AUDIT = "banking.audit.v1";

    @Bean
    NewTopic completedTransactionsTopic() {
        return TopicBuilder.name(TRANSACTIONS).partitions(1).replicas(1).build();
    }

    @Bean
    NewTopic postingsTopic() {
        return TopicBuilder.name(POSTINGS).partitions(1).replicas(1).build();
    }

    @Bean
    NewTopic auditTopic() {
        return TopicBuilder.name(AUDIT).partitions(1).replicas(1).build();
    }
}

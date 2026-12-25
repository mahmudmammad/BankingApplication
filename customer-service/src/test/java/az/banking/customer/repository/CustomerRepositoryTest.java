package az.banking.customer.repository;

import az.banking.customer.model.Customer;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(properties = "spring.datasource.url=${TEST_DB_URL}")
@EnabledIfEnvironmentVariable(named = "TEST_DB_URL", matches = "jdbc:postgresql:.*")
@Transactional
class CustomerRepositoryTest {
    @Autowired CustomerRepository customerRepository;
    @Autowired EntityManager entityManager;

    @Test
    void loadsCustomerFromPostgresAfterClearingPersistenceContext() {
        Customer saved = customerRepository.saveAndFlush(new Customer("Ayla"));
        entityManager.clear();

        Customer loaded = customerRepository.findById(saved.getId()).orElseThrow();
        assertThat(loaded.getDisplayName()).isEqualTo("Ayla");
    }
}

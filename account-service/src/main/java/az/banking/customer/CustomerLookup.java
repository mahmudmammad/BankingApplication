package az.banking.customer;

import java.util.UUID;

public interface CustomerLookup {
    boolean exists(UUID customerId);
}

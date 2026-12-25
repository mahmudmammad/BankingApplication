package az.banking.customer.model;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.util.UUID;

@Entity
@Table(name = "customers")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Customer {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "display_name", nullable = false)
    private String displayName;

    @JsonIgnore
    private String ownerSubject;

    public Customer(String displayName, String ownerSubject) {
        this(displayName);
        this.ownerSubject = ownerSubject;
    }

    public Customer(String displayName) {
        this.displayName = displayName;
    }
}

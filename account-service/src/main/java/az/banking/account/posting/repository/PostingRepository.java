package az.banking.account.posting.repository;

import az.banking.account.posting.model.Posting;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface PostingRepository extends JpaRepository<Posting, UUID> {
    Optional<Posting> findByAccountIdAndRequestKey(UUID accountId, String requestKey);
}

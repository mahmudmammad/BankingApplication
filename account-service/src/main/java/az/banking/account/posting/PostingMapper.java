package az.banking.account.posting;

import az.banking.account.posting.model.Posting;
import az.banking.transaction.dto.TransactionResponse;

public final class PostingMapper {
    private PostingMapper() {}

    public static TransactionResponse toResponse(Posting posting) {
        return new TransactionResponse(posting.getId(), posting.getType(), posting.getAccountId(),
                posting.getDestinationAccountId(), posting.getAmount(), "AZN", posting.getCreatedAt());
    }
}

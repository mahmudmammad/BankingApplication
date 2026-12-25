package az.banking.common.exception;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

@Getter
@RequiredArgsConstructor
public enum ErrorCode {
    ACCOUNT_NOT_FOUND(HttpStatus.NOT_FOUND, "Account not found"),
    PROFILE_ALREADY_EXISTS(HttpStatus.CONFLICT, "Customer profile already exists"),
    CUSTOMER_NOT_FOUND(HttpStatus.NOT_FOUND, "Customer not found"),
    TRANSACTION_NOT_FOUND(HttpStatus.NOT_FOUND, "Transaction not found"),
    INSUFFICIENT_BALANCE(HttpStatus.CONFLICT, "Insufficient account balance"),
    INVALID_ACCOUNT_STATUS(HttpStatus.CONFLICT, "Account status does not allow this operation"),
    IDEMPOTENCY_CONFLICT(HttpStatus.CONFLICT, "Idempotency key already used for a different request"),
    INVALID_AMOUNT(HttpStatus.BAD_REQUEST, "Amount must be positive and fit within 17 integer and 2 decimal digits"),
    INVALID_TRANSFER(HttpStatus.BAD_REQUEST, "Transfer requires two different accounts"),
    INVALID_IDEMPOTENCY_KEY(HttpStatus.BAD_REQUEST, "Idempotency-Key must be nonblank and at most 128 characters"),
    INVALID_PAGE(HttpStatus.BAD_REQUEST, "Page must be nonnegative and size must be between 1 and 100"),
    INVALID_ACCOUNT_ID(HttpStatus.BAD_REQUEST, "Account ID is required");

    private final HttpStatus status;
    private final String message;
}

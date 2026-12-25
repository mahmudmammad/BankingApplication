package az.banking.account.exception;

import az.banking.common.exception.BusinessException;
import az.banking.common.exception.ErrorCode;

public class InvalidAccountStatusException extends BusinessException {
    public InvalidAccountStatusException() {
        super(ErrorCode.INVALID_ACCOUNT_STATUS);
    }
}

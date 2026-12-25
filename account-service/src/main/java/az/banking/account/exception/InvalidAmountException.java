package az.banking.account.exception;

import az.banking.common.exception.BusinessException;
import az.banking.common.exception.ErrorCode;

public class InvalidAmountException extends BusinessException {
    public InvalidAmountException() {
        super(ErrorCode.INVALID_AMOUNT);
    }
}

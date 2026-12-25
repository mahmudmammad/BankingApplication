package az.banking.account.exception;

import az.banking.common.exception.BusinessException;
import az.banking.common.exception.ErrorCode;

public class InsufficientBalanceException extends BusinessException {
    public InsufficientBalanceException() {
        super(ErrorCode.INSUFFICIENT_BALANCE);
    }
}

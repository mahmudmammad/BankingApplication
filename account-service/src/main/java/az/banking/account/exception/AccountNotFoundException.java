package az.banking.account.exception;

import az.banking.common.exception.BusinessException;
import az.banking.common.exception.ErrorCode;

public class AccountNotFoundException extends BusinessException {
    public AccountNotFoundException() {
        super(ErrorCode.ACCOUNT_NOT_FOUND);
    }
}

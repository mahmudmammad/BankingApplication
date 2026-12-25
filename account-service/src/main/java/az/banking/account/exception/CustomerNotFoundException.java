package az.banking.account.exception;

import az.banking.common.exception.BusinessException;
import az.banking.common.exception.ErrorCode;

public class CustomerNotFoundException extends BusinessException {
    public CustomerNotFoundException() {
        super(ErrorCode.CUSTOMER_NOT_FOUND);
    }
}

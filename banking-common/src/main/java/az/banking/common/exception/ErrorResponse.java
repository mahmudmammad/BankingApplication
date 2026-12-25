package az.banking.common.exception;

import lombok.Value;

@Value
public class ErrorResponse {
    int status;
    String code;
    String message;
}

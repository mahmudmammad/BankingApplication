package az.banking.common.exception;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.TypeMismatchException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(BusinessException.class)
    public ResponseEntity<ErrorResponse> handleBusinessException(BusinessException exception) {
        ErrorCode errorCode = exception.getErrorCode();
        ErrorResponse error = new ErrorResponse(errorCode.getStatus().value(), errorCode.name(), errorCode.getMessage());
        return ResponseEntity.status(errorCode.getStatus()).body(error);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ErrorResponse> handleValidation(MethodArgumentNotValidException exception) {
        List<String> messages = new ArrayList<>();
        for (FieldError fieldError : exception.getBindingResult().getFieldErrors()) {
            messages.add(fieldError.getField() + " " + fieldError.getDefaultMessage());
        }

        if (messages.isEmpty()) {
            messages.add("Invalid request");
        }

        Collections.sort(messages);
        return badRequest("VALIDATION_ERROR", String.join(", ", messages));
    }

    @ExceptionHandler(MissingRequestHeaderException.class)
    public ResponseEntity<ErrorResponse> handleMissingHeader(MissingRequestHeaderException exception) {
        return badRequest("MISSING_HEADER", exception.getHeaderName() + " is required");
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ErrorResponse> handleInvalidBody() {
        return badRequest("INVALID_REQUEST_BODY", "Request body is missing or invalid");
    }

    @ExceptionHandler(TypeMismatchException.class)
    public ResponseEntity<ErrorResponse> handleInvalidParameter() {
        return badRequest("TYPE_MISMATCH", "Invalid request parameter type");
    }

    private ResponseEntity<ErrorResponse> badRequest(String code, String message) {
        ErrorResponse error = new ErrorResponse(400, code, message);
        return ResponseEntity.badRequest().body(error);
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ErrorResponse> handleAccessDenied() {
        return ResponseEntity.status(403).body(new ErrorResponse(403, "FORBIDDEN", "Access denied"));
    }

    @ExceptionHandler(RestClientException.class)
    public ResponseEntity<?> handleServiceError(RestClientException exception) {
        if (exception instanceof RestClientResponseException response && response.getStatusCode().is4xxClientError()) {
            return ResponseEntity.status(response.getStatusCode()).contentType(MediaType.APPLICATION_JSON)
                    .body(response.getResponseBodyAsByteArray());
        }
        return ResponseEntity.status(503).body(new ErrorResponse(503, "SERVICE_UNAVAILABLE", "Service unavailable"));
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorResponse> handleOtherExceptions(Exception exception) {
        // Keep Spring's status and headers for errors such as 405 Method Not Allowed.
        if (exception instanceof org.springframework.web.ErrorResponse springError) {
            return handleSpringError(springError);
        }

        log.error("Unexpected request failure", exception);
        ErrorResponse error = new ErrorResponse(500, "INTERNAL_SERVER_ERROR", "An unexpected error occurred");
        return ResponseEntity.internalServerError().body(error);
    }

    private ResponseEntity<ErrorResponse> handleSpringError(org.springframework.web.ErrorResponse springError) {
        int status = springError.getStatusCode().value();
        HttpStatus httpStatus = HttpStatus.resolve(status);
        ErrorResponse error;
        if (httpStatus == null) {
            error = new ErrorResponse(status, "HTTP_ERROR", "Request failed");
        } else {
            error = new ErrorResponse(status, httpStatus.name(), httpStatus.getReasonPhrase());
        }
        return ResponseEntity.status(status).headers(springError.getHeaders()).body(error);
    }
}

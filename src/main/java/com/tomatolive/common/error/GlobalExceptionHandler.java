package com.tomatolive.common.error;

import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/**
 * Turns every exception into {@link ErrorResponse}. The parent class recognises Spring's own
 * exceptions (bad JSON, unknown path, wrong method) and sends them to handleExceptionInternal.
 * Errors are always JSON, even for a client that asked only for an event stream.
 */
@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(ApiException.class)
    ResponseEntity<ErrorResponse> handleApiException(ApiException ex) {
        return ResponseEntity.status(ex.code().status()).contentType(MediaType.APPLICATION_JSON).body(ErrorResponse.of(ex.code(), ex.getMessage()));
    }

    /** Redis or PostgreSQL is unreachable or too slow: worth retrying, unlike a bug. */
    @ExceptionHandler({DataAccessResourceFailureException.class, QueryTimeoutException.class})
    ResponseEntity<ErrorResponse> handleUnavailable(Exception ex) {
        log.error("A data store is unavailable: {}", ex.toString());
        return ResponseEntity.status(ErrorCode.SERVICE_UNAVAILABLE.status()).contentType(MediaType.APPLICATION_JSON)
                .body(ErrorResponse.of(ErrorCode.SERVICE_UNAVAILABLE, "Temporarily unavailable, please retry"));
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<ErrorResponse> handleUnexpected(Exception ex) {
        log.error("Unhandled exception", ex);
        return ResponseEntity.internalServerError().contentType(MediaType.APPLICATION_JSON)
                .body(ErrorResponse.of(ErrorCode.INTERNAL_ERROR, "Something went wrong"));
    }

    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(
            MethodArgumentNotValidException ex, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        List<ErrorResponse.FieldProblem> details = ex.getBindingResult().getFieldErrors().stream()
                .map(e -> new ErrorResponse.FieldProblem(e.getField(), e.getDefaultMessage()))
                .toList();
        return ResponseEntity.badRequest().contentType(MediaType.APPLICATION_JSON)
                .body(ErrorResponse.of(ErrorCode.INVALID_REQUEST, "Request validation failed", details));
    }

    @Override
    protected ResponseEntity<Object> handleExceptionInternal(
            Exception ex, Object body, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        if (status.is5xxServerError()) {
            log.error("Request failed", ex);
        }
        HttpStatus known = HttpStatus.resolve(status.value());
        String message = switch (status.value()) {
            case 400 -> "Malformed request";
            case 404 -> "Resource not found";
            default -> known == null ? "Request failed" : known.getReasonPhrase();
        };
        return ResponseEntity.status(status).headers(headers).contentType(MediaType.APPLICATION_JSON)
                .body(ErrorResponse.of(ErrorCode.fromStatus(status), message));
    }
}

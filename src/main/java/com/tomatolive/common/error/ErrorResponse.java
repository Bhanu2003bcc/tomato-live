package com.tomatolive.common.error;

import com.tomatolive.common.web.CorrelationIdFilter;
import java.util.List;
import org.slf4j.MDC;

/** The single error format used by every endpoint. */
public record ErrorResponse(Body error, String correlationId) {

    public record Body(String code, String message, List<FieldProblem> details) {
    }

    public record FieldProblem(String field, String message) {
    }

    public static ErrorResponse of(ErrorCode code, String message) {
        return of(code, message, List.of());
    }

    public static ErrorResponse of(ErrorCode code, String message, List<FieldProblem> details) {
        return new ErrorResponse(new Body(code.name(), message, details), MDC.get(CorrelationIdFilter.MDC_KEY));
    }
}

package com.nova.common;

import jakarta.servlet.http.HttpServletRequest;
import java.net.URI;
import java.time.Instant;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * Global exception handler producing RFC 9457 Problem Details payloads.
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ProblemDetail handleValidation(
            MethodArgumentNotValidException ex, HttpServletRequest request) {
        ProblemDetail problem =
                ProblemDetail.forStatusAndDetail(
                        HttpStatus.BAD_REQUEST, "Request payload validation failed.");
        problem.setType(URI.create("https://nova.aiot.local/problems/validation-failed"));
        problem.setTitle("Validation Failed");
        problem.setInstance(URI.create(request.getRequestURI()));
        problem.setProperty("timestamp", Instant.now().toString());
        problem.setProperty("errorCode", "VALIDATION_FAILED");
        List<FieldViolation> errors =
                ex.getBindingResult().getFieldErrors().stream()
                        .map(err -> new FieldViolation(err.getField(), err.getDefaultMessage()))
                        .toList();
        problem.setProperty("errors", errors);
        return problem;
    }

    public record FieldViolation(String field, String message) {}
}

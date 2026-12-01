package com.nova.common;

import org.springframework.http.HttpStatus;

/** Base domain exception mapped to RFC 9457 ProblemDetail by GlobalExceptionHandler. */
public class ApiException extends RuntimeException {

    private final HttpStatus status;
    private final String errorCode;
    private final String title;
    private final String problemType;

    public ApiException(
            HttpStatus status, String errorCode, String title, String problemType, String detail) {
        super(detail);
        this.status = status;
        this.errorCode = errorCode;
        this.title = title;
        this.problemType = problemType;
    }

    public HttpStatus getStatus() {
        return status;
    }

    public String getErrorCode() {
        return errorCode;
    }

    public String getTitle() {
        return title;
    }

    public String getProblemType() {
        return problemType;
    }
}

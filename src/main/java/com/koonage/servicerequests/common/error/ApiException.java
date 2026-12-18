package com.koonage.servicerequests.common.error;

import java.util.List;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;

/**
 * Base type for expected business failures. The message is safe to return to clients as the problem detail.
 */
public abstract class ApiException extends RuntimeException {

    private final HttpStatus status;
    private final String title;
    private final List<FieldViolation> violations;

    protected ApiException(HttpStatus status, String title, String detail) {
        this(status, title, detail, List.of());
    }

    protected ApiException(HttpStatus status, String title, String detail, List<FieldViolation> violations) {
        super(detail);
        this.status = status;
        this.title = title;
        this.violations = List.copyOf(violations);
    }

    public HttpStatus getStatus() {
        return status;
    }

    public String getTitle() {
        return title;
    }

    public List<FieldViolation> getViolations() {
        return violations;
    }

    /** Extra response headers, such as Retry-After. */
    public HttpHeaders getHeaders() {
        return new HttpHeaders();
    }
}

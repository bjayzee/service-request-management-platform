package com.koonage.servicerequests.common.error;

import java.util.List;

import org.springframework.http.HttpStatus;

/** A validation failure that can only be detected in the service layer (for example, an inactive category). */
public class BadRequestException extends ApiException {

    public BadRequestException(String field, String message) {
        super(HttpStatus.BAD_REQUEST, "Bad Request", "Request validation failed",
                List.of(new FieldViolation(field, message)));
    }
}

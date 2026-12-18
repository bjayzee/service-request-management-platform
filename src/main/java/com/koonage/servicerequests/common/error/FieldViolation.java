package com.koonage.servicerequests.common.error;

/** A single field-level validation problem returned in the {@code errors} member of a problem response. */
public record FieldViolation(String field, String message) {
}

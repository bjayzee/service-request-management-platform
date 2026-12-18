package com.koonage.servicerequests.request;

import java.time.Instant;
import java.util.UUID;

/**
 * Optional list filters, combined with AND. {@code createdFrom} is inclusive and {@code createdTo} exclusive.
 */
public record RequestSearchCriteria(
        RequestStatus status,
        Long categoryId,
        Priority priority,
        UUID assigneeId,
        String keywords,
        Instant createdFrom,
        Instant createdTo) {

    public static RequestSearchCriteria none() {
        return new RequestSearchCriteria(null, null, null, null, null, null, null);
    }
}

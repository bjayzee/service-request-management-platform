package com.koonage.servicerequests.request.event;

import java.time.Instant;
import java.util.UUID;

import com.koonage.servicerequests.request.RequestStatus;

/**
 * Published synchronously inside the transaction that changes the status. The audit listener writes the history row
 * in that same transaction, so the status change and its audit record commit or roll back together.
 *
 * @param fromStatus {@code null} for the initial OPEN state of a new request
 */
public record RequestStatusChangedEvent(UUID requestId, RequestStatus fromStatus, RequestStatus toStatus,
        UUID actorId, String comment, Instant occurredAt) {
}

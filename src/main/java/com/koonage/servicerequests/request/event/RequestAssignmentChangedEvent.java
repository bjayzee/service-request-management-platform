package com.koonage.servicerequests.request.event;

import java.time.Instant;
import java.util.UUID;

/** Published synchronously inside the assignment transaction; see {@link RequestStatusChangedEvent}. */
public record RequestAssignmentChangedEvent(UUID requestId, UUID previousAssigneeId, UUID newAssigneeId,
        UUID actorId, String comment, Instant occurredAt) {
}

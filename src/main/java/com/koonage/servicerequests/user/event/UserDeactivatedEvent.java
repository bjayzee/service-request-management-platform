package com.koonage.servicerequests.user.event;

import java.util.UUID;

/**
 * Published synchronously inside the transaction that deactivates an account, so that dependent state (such as
 * refresh tokens) is revoked atomically with the deactivation.
 */
public record UserDeactivatedEvent(UUID userId) {
}

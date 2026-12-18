package com.koonage.servicerequests.auth;

import java.time.Clock;

import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.koonage.servicerequests.user.event.UserDeactivatedEvent;

/** Revokes every refresh token of a deactivated user, in the deactivating transaction. */
@Component
class SessionRevocationListener {

    private final RefreshTokenRepository refreshTokens;
    private final Clock clock;

    SessionRevocationListener(RefreshTokenRepository refreshTokens, Clock clock) {
        this.refreshTokens = refreshTokens;
        this.clock = clock;
    }

    @EventListener
    @Transactional(propagation = Propagation.MANDATORY)
    public void on(UserDeactivatedEvent event) {
        refreshTokens.revokeAllForUser(event.userId(), clock.instant());
    }
}

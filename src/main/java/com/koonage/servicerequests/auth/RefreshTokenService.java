package com.koonage.servicerequests.auth;

import java.time.Clock;
import java.time.Instant;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.koonage.servicerequests.common.security.JwtProperties;
import com.koonage.servicerequests.common.security.OpaqueTokens;
import com.koonage.servicerequests.user.Role;
import com.koonage.servicerequests.user.User;

/**
 * Refresh-token lifecycle: issue, rotate on every use, and revoke the whole family when a rotated (already used)
 * token is presented again, which indicates the token may have been stolen.
 */
@Service
public class RefreshTokenService {

    private static final Logger log = LoggerFactory.getLogger(RefreshTokenService.class);

    private final RefreshTokenRepository repository;
    private final JwtProperties properties;
    private final Clock clock;

    public RefreshTokenService(RefreshTokenRepository repository, JwtProperties properties, Clock clock) {
        this.repository = repository;
        this.properties = properties;
        this.clock = clock;
    }

    public record Rotation(UUID userId, Role role, IssuedToken refreshToken) {
    }

    @Transactional
    public IssuedToken issue(User user, UUID familyId) {
        String raw = OpaqueTokens.generate();
        Instant expiresAt = clock.instant().plus(properties.refreshTtl());
        repository.save(new RefreshToken(user, OpaqueTokens.sha256Hex(raw), familyId, expiresAt));
        return new IssuedToken(raw, expiresAt);
    }

    /**
     * Exchanges a refresh token for a new one in the same family. Family revocation on reuse must be committed even
     * though the call fails, hence {@code noRollbackFor}.
     */
    @Transactional(noRollbackFor = InvalidRefreshTokenException.class)
    public Rotation rotate(String rawToken) {
        Instant now = clock.instant();
        RefreshToken token = repository.findByTokenHashForUpdate(OpaqueTokens.sha256Hex(rawToken))
                .orElseThrow(InvalidRefreshTokenException::new);
        if (token.isRevoked()) {
            int revoked = repository.revokeFamily(token.getFamilyId(), now);
            log.warn("Refresh token reuse detected; revoked token family {} ({} active tokens)",
                    token.getFamilyId(), revoked);
            throw new InvalidRefreshTokenException();
        }
        if (token.isExpired(now)) {
            throw new InvalidRefreshTokenException();
        }
        User user = token.getUser();
        if (!user.isActive()) {
            repository.revokeFamily(token.getFamilyId(), now);
            throw new InvalidRefreshTokenException();
        }
        token.revoke(now);
        IssuedToken next = issue(user, token.getFamilyId());
        return new Rotation(user.getId(), user.getRole(), next);
    }

    /** Revokes the session (token family) of the given token if it belongs to the user. Idempotent. */
    @Transactional
    public void revokeFamily(String rawToken, UUID userId) {
        repository.findByTokenHash(OpaqueTokens.sha256Hex(rawToken))
                .filter(token -> token.getUser().getId().equals(userId))
                .ifPresent(token -> repository.revokeFamily(token.getFamilyId(), clock.instant()));
    }
}

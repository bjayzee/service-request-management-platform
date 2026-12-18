package com.koonage.servicerequests.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.koonage.servicerequests.common.security.JwtProperties;
import com.koonage.servicerequests.common.security.OpaqueTokens;
import com.koonage.servicerequests.support.TestEntities;
import com.koonage.servicerequests.user.Role;
import com.koonage.servicerequests.user.User;

@ExtendWith(MockitoExtension.class)
class RefreshTokenServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-17T12:00:00Z");

    @Mock
    RefreshTokenRepository repository;

    RefreshTokenService service;
    User user = TestEntities.user(Role.CUSTOMER);
    UUID family = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        var properties = new JwtProperties("x".repeat(32), "test", Duration.ofMinutes(15), Duration.ofDays(7));
        service = new RefreshTokenService(repository, properties, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @Test
    void issueStoresOnlyTheHash() {
        IssuedToken issued = service.issue(user, family);

        ArgumentCaptor<RefreshToken> saved = ArgumentCaptor.forClass(RefreshToken.class);
        verify(repository).save(saved.capture());
        assertThat(saved.getValue().getTokenHash()).isEqualTo(OpaqueTokens.sha256Hex(issued.value()))
                .isNotEqualTo(issued.value());
        assertThat(saved.getValue().getExpiresAt()).isEqualTo(NOW.plus(Duration.ofDays(7)));
        assertThat(saved.getValue().getFamilyId()).isEqualTo(family);
    }

    @Test
    void rotationRevokesTheUsedTokenAndIssuesOneInTheSameFamily() {
        RefreshToken current = new RefreshToken(user, OpaqueTokens.sha256Hex("raw"), family, NOW.plusSeconds(60));
        when(repository.findByTokenHashForUpdate(OpaqueTokens.sha256Hex("raw"))).thenReturn(Optional.of(current));

        var rotation = service.rotate("raw");

        assertThat(current.isRevoked()).isTrue();
        assertThat(rotation.userId()).isEqualTo(user.getId());
        ArgumentCaptor<RefreshToken> saved = ArgumentCaptor.forClass(RefreshToken.class);
        verify(repository).save(saved.capture());
        assertThat(saved.getValue().getFamilyId()).isEqualTo(family);
        assertThat(rotation.refreshToken().value()).isNotEqualTo("raw");
    }

    @Test
    void reuseOfARotatedTokenRevokesTheWholeFamily() {
        RefreshToken used = new RefreshToken(user, OpaqueTokens.sha256Hex("raw"), family, NOW.plusSeconds(60));
        used.revoke(NOW.minusSeconds(5));
        when(repository.findByTokenHashForUpdate(any())).thenReturn(Optional.of(used));

        assertThatThrownBy(() -> service.rotate("raw")).isInstanceOf(InvalidRefreshTokenException.class);
        verify(repository).revokeFamily(family, NOW);
        verify(repository, never()).save(any());
    }

    @Test
    void expiredOrUnknownTokensAreRejected() {
        RefreshToken expired = new RefreshToken(user, OpaqueTokens.sha256Hex("old"), family, NOW);
        when(repository.findByTokenHashForUpdate(OpaqueTokens.sha256Hex("old"))).thenReturn(Optional.of(expired));
        when(repository.findByTokenHashForUpdate(OpaqueTokens.sha256Hex("unknown"))).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.rotate("old")).isInstanceOf(InvalidRefreshTokenException.class);
        assertThatThrownBy(() -> service.rotate("unknown")).isInstanceOf(InvalidRefreshTokenException.class);
        verify(repository, never()).save(any());
    }

    @Test
    void inactiveUserCannotRefresh() {
        user.deactivate();
        RefreshToken token = new RefreshToken(user, OpaqueTokens.sha256Hex("raw"), family, NOW.plusSeconds(60));
        when(repository.findByTokenHashForUpdate(any())).thenReturn(Optional.of(token));

        assertThatThrownBy(() -> service.rotate("raw")).isInstanceOf(InvalidRefreshTokenException.class);
        verify(repository).revokeFamily(family, NOW);
    }
}

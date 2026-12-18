package com.koonage.servicerequests.administration;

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

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import com.koonage.servicerequests.administration.dto.AcceptInvitationRequest;
import com.koonage.servicerequests.administration.dto.CreateInvitationRequest;
import com.koonage.servicerequests.common.error.BadRequestException;
import com.koonage.servicerequests.common.error.ConflictException;
import com.koonage.servicerequests.common.security.CurrentUser;
import com.koonage.servicerequests.common.security.OpaqueTokens;
import com.koonage.servicerequests.support.TestEntities;
import com.koonage.servicerequests.user.Role;
import com.koonage.servicerequests.user.User;
import com.koonage.servicerequests.user.UserRepository;

@ExtendWith(MockitoExtension.class)
class InvitationServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-18T09:00:00Z");
    private static final String TOKEN = "invitation-token";

    @Mock
    AdminInvitationRepository invitations;
    @Mock
    UserRepository users;
    @Mock
    AccountHistoryRepository history;
    @Mock
    PasswordEncoder passwordEncoder;

    InvitationService service;
    User inviter = TestEntities.user(Role.ADMIN);

    @BeforeEach
    void setUp() {
        service = new InvitationService(invitations, users, history, passwordEncoder,
                new InvitationProperties(Duration.ofHours(72)), Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @Test
    void inviteReturnsAOneTimeTokenStoredOnlyAsAHash() {
        when(users.existsByEmail("new.admin@example.com")).thenReturn(false);
        when(users.findById(inviter.getId())).thenReturn(Optional.of(inviter));
        when(invitations.findOpenByEmailForUpdate("new.admin@example.com")).thenReturn(Optional.empty());
        when(invitations.save(any(AdminInvitation.class))).thenAnswer(invocation -> invocation.getArgument(0));

        var created = service.invite(new CurrentUser(inviter.getId(), true),
                new CreateInvitationRequest("  New.Admin@Example.com "));

        ArgumentCaptor<AdminInvitation> saved = ArgumentCaptor.forClass(AdminInvitation.class);
        verify(invitations).save(saved.capture());
        assertThat(saved.getValue().getEmail()).isEqualTo("new.admin@example.com");
        assertThat(saved.getValue().getTokenHash()).isEqualTo(OpaqueTokens.sha256Hex(created.invitationToken()));
        assertThat(saved.getValue().getExpiresAt()).isEqualTo(NOW.plus(Duration.ofHours(72)));
        assertThat(created.invitation().status()).isEqualTo(InvitationStatus.PENDING);
    }

    @Test
    void reinvitingAnAddressRevokesItsOpenInvitation() {
        AdminInvitation previous = invitation(NOW.plusSeconds(60));
        when(users.existsByEmail("new.admin@example.com")).thenReturn(false);
        when(users.findById(inviter.getId())).thenReturn(Optional.of(inviter));
        when(invitations.findOpenByEmailForUpdate("new.admin@example.com")).thenReturn(Optional.of(previous));
        when(invitations.save(any(AdminInvitation.class))).thenAnswer(invocation -> invocation.getArgument(0));

        service.invite(new CurrentUser(inviter.getId(), true), new CreateInvitationRequest("new.admin@example.com"));

        assertThat(previous.statusAt(NOW)).isEqualTo(InvitationStatus.REVOKED);
    }

    @Test
    void cannotInviteAnExistingAccount() {
        when(users.existsByEmail("taken@example.com")).thenReturn(true);
        assertThatThrownBy(() -> service.invite(new CurrentUser(inviter.getId(), true),
                new CreateInvitationRequest("taken@example.com")))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("/role");
        verify(invitations, never()).save(any());
    }

    @Test
    void acceptCreatesAnAdministratorAndConsumesTheInvitation() {
        AdminInvitation open = invitation(NOW.plusSeconds(60));
        when(invitations.findByTokenHashForUpdate(OpaqueTokens.sha256Hex(TOKEN))).thenReturn(Optional.of(open));
        when(users.existsByEmail("new.admin@example.com")).thenReturn(false);
        when(passwordEncoder.encode("Passw0rd123")).thenReturn("hashed");
        when(users.save(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));

        var created = service.accept(new AcceptInvitationRequest(TOKEN, "New Admin", "Passw0rd123"));

        assertThat(created.role()).isEqualTo(Role.ADMIN);
        assertThat(created.email()).isEqualTo("new.admin@example.com");
        assertThat(open.statusAt(NOW)).isEqualTo(InvitationStatus.ACCEPTED);
        ArgumentCaptor<AccountHistoryEntry> entry = ArgumentCaptor.forClass(AccountHistoryEntry.class);
        verify(history).save(entry.capture());
        assertThat(entry.getValue().getAction()).isEqualTo(AccountAction.CREATED_BY_INVITATION);
        assertThat(entry.getValue().getChangedBy()).isSameAs(inviter);
    }

    @Test
    void expiredRevokedOrUnknownTokensAreRejected() {
        when(invitations.findByTokenHashForUpdate(OpaqueTokens.sha256Hex("expired")))
                .thenReturn(Optional.of(invitation(NOW)));
        AdminInvitation revoked = invitation(NOW.plusSeconds(60));
        revoked.revoke(inviter, NOW.minusSeconds(1));
        when(invitations.findByTokenHashForUpdate(OpaqueTokens.sha256Hex("revoked")))
                .thenReturn(Optional.of(revoked));
        when(invitations.findByTokenHashForUpdate(OpaqueTokens.sha256Hex("unknown"))).thenReturn(Optional.empty());

        for (String token : new String[] {"expired", "revoked", "unknown"}) {
            assertThatThrownBy(() -> service.accept(new AcceptInvitationRequest(token, "X Y", "Passw0rd123")))
                    .isInstanceOf(BadRequestException.class);
        }
        verify(users, never()).save(any());
    }

    @Test
    void invitationLosesItsAuthorityWhenTheInviterIsNoLongerAnActiveAdministrator() {
        inviter.deactivate();
        when(invitations.findByTokenHashForUpdate(OpaqueTokens.sha256Hex(TOKEN)))
                .thenReturn(Optional.of(invitation(NOW.plusSeconds(60))));

        assertThatThrownBy(() -> service.accept(new AcceptInvitationRequest(TOKEN, "X Y", "Passw0rd123")))
                .isInstanceOf(BadRequestException.class);
        verify(users, never()).save(any());
    }

    private AdminInvitation invitation(Instant expiresAt) {
        return new AdminInvitation("new.admin@example.com", OpaqueTokens.sha256Hex(TOKEN), inviter,
                NOW.minusSeconds(3600), expiresAt);
    }
}

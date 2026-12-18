package com.koonage.servicerequests.administration;

import java.time.Clock;
import java.time.Instant;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

import com.koonage.servicerequests.administration.dto.AcceptInvitationRequest;
import com.koonage.servicerequests.administration.dto.CreateInvitationRequest;
import com.koonage.servicerequests.administration.dto.CreatedInvitationResponse;
import com.koonage.servicerequests.administration.dto.InvitationResponse;
import com.koonage.servicerequests.common.error.BadRequestException;
import com.koonage.servicerequests.common.error.ConflictException;
import com.koonage.servicerequests.common.error.NotFoundException;
import com.koonage.servicerequests.common.security.CurrentUser;
import com.koonage.servicerequests.common.security.OpaqueTokens;
import com.koonage.servicerequests.common.web.PageResponse;
import com.koonage.servicerequests.user.Credentials;
import com.koonage.servicerequests.user.Role;
import com.koonage.servicerequests.user.User;
import com.koonage.servicerequests.user.UserRepository;
import com.koonage.servicerequests.user.dto.UserResponse;

/**
 * Administrator onboarding by invitation. An administrator invites an e-mail address and receives a one-time token
 * (e-mail delivery is out of scope for this release, so the token is shared out of band). The invitee redeems it,
 * choosing their own name and password, which creates an active ADMIN account for the invited address.
 */
@Service
public class InvitationService {

    private static final Logger log = LoggerFactory.getLogger(InvitationService.class);
    private static final String INVALID_TOKEN = "is invalid, expired, revoked or already used";

    private final AdminInvitationRepository invitations;
    private final UserRepository users;
    private final AccountHistoryRepository history;
    private final PasswordEncoder passwordEncoder;
    private final InvitationProperties properties;
    private final Clock clock;

    public InvitationService(AdminInvitationRepository invitations, UserRepository users,
            AccountHistoryRepository history, PasswordEncoder passwordEncoder, InvitationProperties properties,
            Clock clock) {
        this.invitations = invitations;
        this.users = users;
        this.history = history;
        this.passwordEncoder = passwordEncoder;
        this.properties = properties;
        this.clock = clock;
    }

    /** Creates an invitation, replacing (revoking) any open invitation for the same address. */
    @Transactional
    @PreAuthorize("hasRole('ADMIN')")
    public CreatedInvitationResponse invite(CurrentUser actor, CreateInvitationRequest command) {
        String email = Credentials.normalizeEmail(command.email());
        if (users.existsByEmail(email)) {
            throw new ConflictException("An account with this e-mail address already exists. To make it an "
                    + "administrator, use PATCH /api/v1/admin/users/{id}/role.");
        }
        User inviter = users.findById(actor.id())
                .orElseThrow(() -> new IllegalStateException("Authenticated user no longer exists"));
        Instant now = clock.instant();
        invitations.findOpenByEmailForUpdate(email).ifPresent(previous -> previous.revoke(inviter, now));
        // Flush the revocation before inserting: only one open invitation per address is allowed.
        invitations.flush();

        String token = OpaqueTokens.generate();
        AdminInvitation invitation = invitations.save(new AdminInvitation(email, OpaqueTokens.sha256Hex(token),
                inviter, now, now.plus(properties.ttl())));
        invitations.flush();
        log.info("Administrator invitation {} created", invitation.getId());
        return new CreatedInvitationResponse(InvitationResponse.from(invitation, now), token);
    }

    @Transactional(readOnly = true)
    @PreAuthorize("hasRole('ADMIN')")
    public PageResponse<InvitationResponse> list(InvitationStatus status, int page, int size) {
        Instant now = clock.instant();
        Specification<AdminInvitation> filter = status == null
                ? Specification.allOf()
                : AdminInvitationRepository.withStatus(status, now);
        var pageRequest = PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "createdAt").and(Sort.by("id")));
        return PageResponse.from(invitations.findAll(filter, pageRequest)
                .map(invitation -> InvitationResponse.from(invitation, now)));
    }

    @Transactional
    @PreAuthorize("hasRole('ADMIN')")
    public InvitationResponse revoke(CurrentUser actor, UUID invitationId) {
        AdminInvitation invitation = invitations.findById(invitationId)
                .orElseThrow(() -> new NotFoundException("Invitation not found"));
        Instant now = clock.instant();
        if (!invitation.isOpen()) {
            throw new ConflictException("The invitation has already been " + invitation.statusAt(now) + ".");
        }
        invitation.revoke(users.getReferenceById(actor.id()), now);
        invitations.flush();
        return InvitationResponse.from(invitation, now);
    }

    /** Public: redeems an invitation token and creates the administrator account. */
    @Transactional
    public UserResponse accept(AcceptInvitationRequest command) {
        Instant now = clock.instant();
        AdminInvitation invitation = invitations
                .findByTokenHashForUpdate(OpaqueTokens.sha256Hex(command.invitationToken()))
                .orElseThrow(() -> new BadRequestException("invitationToken", INVALID_TOKEN));
        if (invitation.statusAt(now) != InvitationStatus.PENDING) {
            throw new BadRequestException("invitationToken", INVALID_TOKEN);
        }
        User inviter = invitation.getInvitedBy();
        if (!inviter.isActiveAdmin()) {
            // The inviting administrator has since lost their rights; the invitation no longer carries authority.
            log.warn("Invitation {} rejected: the inviting administrator is no longer active", invitation.getId());
            throw new BadRequestException("invitationToken", INVALID_TOKEN);
        }
        if (users.existsByEmail(invitation.getEmail())) {
            throw new ConflictException("An account with this e-mail address already exists.");
        }
        Credentials.requireHashablePassword("password", command.password());

        User admin = users.save(new User(invitation.getEmail(), passwordEncoder.encode(command.password()),
                command.fullName(), Role.ADMIN));
        invitation.accept(admin, now);
        history.save(new AccountHistoryEntry(admin.getId(), AccountAction.CREATED_BY_INVITATION, null,
                Role.ADMIN.name(), inviter, "Invitation " + invitation.getId(), now));
        users.flush();
        log.info("Invitation {} accepted; administrator account created", invitation.getId());
        return UserResponse.from(admin);
    }
}

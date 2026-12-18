package com.koonage.servicerequests.administration;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.koonage.servicerequests.administration.dto.AccountHistoryResponse;
import com.koonage.servicerequests.administration.dto.ActiveChangeRequest;
import com.koonage.servicerequests.administration.dto.RoleChangeRequest;
import com.koonage.servicerequests.common.error.ConflictException;
import com.koonage.servicerequests.common.error.NotFoundException;
import com.koonage.servicerequests.common.security.CurrentUser;
import com.koonage.servicerequests.request.RequestStatus;
import com.koonage.servicerequests.request.ServiceRequestRepository;
import com.koonage.servicerequests.user.Role;
import com.koonage.servicerequests.user.User;
import com.koonage.servicerequests.user.UserRepository;
import com.koonage.servicerequests.user.dto.UserResponse;
import com.koonage.servicerequests.user.event.UserDeactivatedEvent;

/**
 * Role changes and (de)activation of accounts by administrators. Guards:
 * <ul>
 * <li>administrators cannot change their own role or deactivate themselves;</li>
 * <li>the last active administrator can never be demoted or deactivated;</li>
 * <li>an administrator with open assigned requests cannot be demoted (reassign them first). Deactivation is still
 * allowed, so access can always be removed immediately; their requests stay assigned for an admin to
 * reassign.</li>
 * </ul>
 * Every change is recorded in the append-only account history.
 */
@Service
public class UserAdministrationService {

    private final UserRepository users;
    private final ServiceRequestRepository requests;
    private final AccountHistoryRepository history;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    public UserAdministrationService(UserRepository users, ServiceRequestRepository requests,
            AccountHistoryRepository history, ApplicationEventPublisher events, Clock clock) {
        this.users = users;
        this.requests = requests;
        this.history = history;
        this.events = events;
        this.clock = clock;
    }

    @Transactional
    @PreAuthorize("hasRole('ADMIN')")
    public UserResponse changeRole(CurrentUser actor, UUID userId, RoleChangeRequest command) {
        rejectSelf(actor, userId, "change your own role");
        List<User> activeAdmins = lockActiveAdmins(actor);
        User target = users.findByIdForUpdate(userId).orElseThrow(() -> new NotFoundException("User not found"));
        Role from = target.getRole();
        if (from == command.role()) {
            return UserResponse.from(target);
        }
        if (from == Role.ADMIN && target.isActive()) {
            ensureNotLastActiveAdmin(target, activeAdmins, "demoted");
            long openWork = requests.countByAssigneeIdAndStatusIn(target.getId(), RequestStatus.ASSIGNED_WORK);
            if (openWork > 0) {
                throw new ConflictException("This administrator has " + openWork
                        + " open assigned request(s). Reassign them before changing the role.");
            }
        }
        target.changeRole(command.role());
        record(target, AccountAction.ROLE_CHANGED, from.name(), command.role().name(), actor, command.comment());
        users.flush();
        return UserResponse.from(target);
    }

    @Transactional
    @PreAuthorize("hasRole('ADMIN')")
    public UserResponse changeActive(CurrentUser actor, UUID userId, ActiveChangeRequest command) {
        rejectSelf(actor, userId, "deactivate or reactivate your own account");
        List<User> activeAdmins = lockActiveAdmins(actor);
        User target = users.findByIdForUpdate(userId).orElseThrow(() -> new NotFoundException("User not found"));
        boolean activate = command.active();
        if (target.isActive() == activate) {
            return UserResponse.from(target);
        }
        if (activate) {
            target.activate();
            record(target, AccountAction.REACTIVATED, "INACTIVE", "ACTIVE", actor, command.comment());
        }
        else {
            if (target.isActiveAdmin()) {
                ensureNotLastActiveAdmin(target, activeAdmins, "deactivated");
            }
            target.deactivate();
            record(target, AccountAction.DEACTIVATED, "ACTIVE", "INACTIVE", actor, command.comment());
            events.publishEvent(new UserDeactivatedEvent(target.getId()));
        }
        users.flush();
        return UserResponse.from(target);
    }

    @Transactional(readOnly = true)
    @PreAuthorize("hasRole('ADMIN')")
    public List<AccountHistoryResponse> history(UUID userId) {
        if (!users.existsById(userId)) {
            throw new NotFoundException("User not found");
        }
        return history.findByUserIdOrderByChangedAtAscIdAsc(userId).stream().map(AccountHistoryResponse::from)
                .toList();
    }

    /**
     * Locks all active administrators so concurrent role/active changes are serialised, and re-checks inside the
     * lock that the acting administrator is still one of them.
     */
    private List<User> lockActiveAdmins(CurrentUser actor) {
        List<User> activeAdmins = users.lockActiveByRole(Role.ADMIN);
        if (activeAdmins.stream().noneMatch(admin -> admin.getId().equals(actor.id()))) {
            throw new AccessDeniedException("Acting user is no longer an active administrator");
        }
        return activeAdmins;
    }

    /**
     * Defence in depth: with self-changes refused and the actor verified inside the lock, removing the target always
     * leaves the actor as an active administrator. This check keeps the invariant explicit should those rules change.
     */
    private static void ensureNotLastActiveAdmin(User target, List<User> activeAdmins, String verb) {
        boolean othersRemain = activeAdmins.stream().anyMatch(admin -> !admin.getId().equals(target.getId()));
        if (!othersRemain) {
            throw new ConflictException("The last active administrator cannot be " + verb + ".");
        }
    }

    private static void rejectSelf(CurrentUser actor, UUID userId, String what) {
        if (actor.id().equals(userId)) {
            throw new ConflictException("You cannot " + what + ". Ask another administrator.");
        }
    }

    private void record(User target, AccountAction action, String from, String to, CurrentUser actor,
            String comment) {
        Instant now = clock.instant();
        history.save(new AccountHistoryEntry(target.getId(), action, from, to, users.getReferenceById(actor.id()),
                comment, now));
    }
}

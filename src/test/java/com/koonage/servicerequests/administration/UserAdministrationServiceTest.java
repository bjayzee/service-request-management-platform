package com.koonage.servicerequests.administration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.access.AccessDeniedException;

import com.koonage.servicerequests.administration.dto.ActiveChangeRequest;
import com.koonage.servicerequests.administration.dto.RoleChangeRequest;
import com.koonage.servicerequests.common.error.ConflictException;
import com.koonage.servicerequests.common.security.CurrentUser;
import com.koonage.servicerequests.request.RequestStatus;
import com.koonage.servicerequests.request.ServiceRequestRepository;
import com.koonage.servicerequests.support.TestEntities;
import com.koonage.servicerequests.user.Role;
import com.koonage.servicerequests.user.User;
import com.koonage.servicerequests.user.UserRepository;
import com.koonage.servicerequests.user.event.UserDeactivatedEvent;

@ExtendWith(MockitoExtension.class)
class UserAdministrationServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-18T09:00:00Z");

    @Mock
    UserRepository users;
    @Mock
    ServiceRequestRepository requests;
    @Mock
    AccountHistoryRepository history;
    @Mock
    ApplicationEventPublisher events;

    UserAdministrationService service;
    User actingAdmin = TestEntities.user(Role.ADMIN);
    User otherAdmin = TestEntities.user(Role.ADMIN);
    User customer = TestEntities.user(Role.CUSTOMER);
    CurrentUser actor = new CurrentUser(actingAdmin.getId(), true);

    @BeforeEach
    void setUp() {
        service = new UserAdministrationService(users, requests, history, events, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @Test
    void promotesACustomerAndRecordsWhoDidIt() {
        when(users.lockActiveByRole(Role.ADMIN)).thenReturn(List.of(actingAdmin));
        when(users.findByIdForUpdate(customer.getId())).thenReturn(Optional.of(customer));
        when(users.getReferenceById(actingAdmin.getId())).thenReturn(actingAdmin);

        var response = service.changeRole(actor, customer.getId(), new RoleChangeRequest(Role.ADMIN, "Support"));

        assertThat(response.role()).isEqualTo(Role.ADMIN);
        ArgumentCaptor<AccountHistoryEntry> entry = ArgumentCaptor.forClass(AccountHistoryEntry.class);
        verify(history).save(entry.capture());
        assertThat(entry.getValue().getAction()).isEqualTo(AccountAction.ROLE_CHANGED);
        assertThat(entry.getValue().getFromValue()).isEqualTo("CUSTOMER");
        assertThat(entry.getValue().getToValue()).isEqualTo("ADMIN");
        assertThat(entry.getValue().getChangedBy()).isSameAs(actingAdmin);
        assertThat(entry.getValue().getComment()).isEqualTo("Support");
        assertThat(entry.getValue().getChangedAt()).isEqualTo(NOW);
    }

    @Test
    void administratorsCannotChangeTheirOwnAccount() {
        assertThatThrownBy(() -> service.changeRole(actor, actingAdmin.getId(),
                new RoleChangeRequest(Role.CUSTOMER, null))).isInstanceOf(ConflictException.class);
        assertThatThrownBy(() -> service.changeActive(actor, actingAdmin.getId(),
                new ActiveChangeRequest(false, null))).isInstanceOf(ConflictException.class);
        verify(users, never()).lockActiveByRole(any());
    }

    @Test
    void concurrentRemovalCannotLeaveTheSystemWithoutAnAdministrator() {
        // Two administrators try to deactivate each other at the same time. The first commits; when the second
        // acquires the lock, its actor is no longer an active administrator, so the change is refused and one
        // active administrator always remains.
        when(users.lockActiveByRole(Role.ADMIN)).thenReturn(List.of(otherAdmin));

        assertThatThrownBy(() -> service.changeActive(actor, otherAdmin.getId(), new ActiveChangeRequest(false, null)))
                .isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> service.changeRole(actor, otherAdmin.getId(),
                new RoleChangeRequest(Role.CUSTOMER, null))).isInstanceOf(AccessDeniedException.class);
        assertThat(otherAdmin.isActiveAdmin()).isTrue();
        verify(users, never()).findByIdForUpdate(any());
    }

    @Test
    void cannotDemoteAnAdministratorWithOpenAssignedRequests() {
        when(users.lockActiveByRole(Role.ADMIN)).thenReturn(List.of(actingAdmin, otherAdmin));
        when(users.findByIdForUpdate(otherAdmin.getId())).thenReturn(Optional.of(otherAdmin));
        when(requests.countByAssigneeIdAndStatusIn(otherAdmin.getId(), RequestStatus.ASSIGNED_WORK)).thenReturn(3L);

        assertThatThrownBy(() -> service.changeRole(actor, otherAdmin.getId(),
                new RoleChangeRequest(Role.CUSTOMER, null)))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("3 open assigned request");
        assertThat(otherAdmin.getRole()).isEqualTo(Role.ADMIN);
        verify(history, never()).save(any());
    }

    @Test
    void deactivationRevokesSessionsAndIsAudited() {
        when(users.lockActiveByRole(Role.ADMIN)).thenReturn(List.of(actingAdmin, otherAdmin));
        when(users.findByIdForUpdate(otherAdmin.getId())).thenReturn(Optional.of(otherAdmin));
        when(users.getReferenceById(actingAdmin.getId())).thenReturn(actingAdmin);

        var response = service.changeActive(actor, otherAdmin.getId(), new ActiveChangeRequest(false, "Left"));

        assertThat(response.active()).isFalse();
        verify(events).publishEvent(new UserDeactivatedEvent(otherAdmin.getId()));
        ArgumentCaptor<AccountHistoryEntry> entry = ArgumentCaptor.forClass(AccountHistoryEntry.class);
        verify(history).save(entry.capture());
        assertThat(entry.getValue().getAction()).isEqualTo(AccountAction.DEACTIVATED);
    }

    @Test
    void settingTheCurrentValueIsANoOp() {
        when(users.lockActiveByRole(Role.ADMIN)).thenReturn(List.of(actingAdmin));
        when(users.findByIdForUpdate(customer.getId())).thenReturn(Optional.of(customer));

        service.changeRole(actor, customer.getId(), new RoleChangeRequest(Role.CUSTOMER, null));
        service.changeActive(actor, customer.getId(), new ActiveChangeRequest(true, null));

        verify(history, never()).save(any());
        verify(events, never()).publishEvent(any());
    }
}

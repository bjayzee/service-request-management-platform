package com.koonage.servicerequests.request;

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
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

import com.koonage.servicerequests.category.CategoryRepository;
import com.koonage.servicerequests.common.error.BadRequestException;
import com.koonage.servicerequests.common.error.ConflictException;
import com.koonage.servicerequests.common.error.NotFoundException;
import com.koonage.servicerequests.common.security.CurrentUser;
import com.koonage.servicerequests.request.dto.AssignmentRequest;
import com.koonage.servicerequests.request.dto.CreateServiceRequestRequest;
import com.koonage.servicerequests.request.dto.StatusChangeRequest;
import com.koonage.servicerequests.request.event.RequestAssignmentChangedEvent;
import com.koonage.servicerequests.request.event.RequestStatusChangedEvent;
import com.koonage.servicerequests.support.TestEntities;
import com.koonage.servicerequests.user.Role;
import com.koonage.servicerequests.user.User;
import com.koonage.servicerequests.user.UserRepository;

@ExtendWith(MockitoExtension.class)
class ServiceRequestServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-17T12:00:00Z");

    @Mock
    ServiceRequestRepository requests;
    @Mock
    CategoryRepository categories;
    @Mock
    UserRepository users;
    @Mock
    ApplicationEventPublisher events;

    ServiceRequestService service;

    User customer = TestEntities.user(Role.CUSTOMER);
    User admin = TestEntities.user(Role.ADMIN);
    User otherAdmin = TestEntities.user(Role.ADMIN);
    CurrentUser adminActor = new CurrentUser(admin.getId(), true);
    ServiceRequest request = TestEntities.request(customer);

    @BeforeEach
    void setUp() {
        service = new ServiceRequestService(requests, categories, users, events, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @Test
    void createUsesAuthenticatedCustomerAndRecordsInitialStatus() {
        when(users.findById(customer.getId())).thenReturn(Optional.of(customer));
        when(categories.findByIdAndActiveTrue(1L)).thenReturn(Optional.of(TestEntities.category()));
        when(requests.save(any(ServiceRequest.class))).thenAnswer(invocation -> {
            ServiceRequest saved = invocation.getArgument(0);
            org.springframework.test.util.ReflectionTestUtils.setField(saved, "id", UUID.randomUUID());
            org.springframework.test.util.ReflectionTestUtils.setField(saved, "version", 0L);
            return saved;
        });

        var response = service.create(new CurrentUser(customer.getId(), false),
                new CreateServiceRequestRequest("Router down", "The router drops the connection.", 1L, Priority.HIGH));

        assertThat(response.status()).isEqualTo(RequestStatus.OPEN);
        assertThat(response.customer().id()).isEqualTo(customer.getId());
        ArgumentCaptor<RequestStatusChangedEvent> event = ArgumentCaptor.forClass(RequestStatusChangedEvent.class);
        verify(events).publishEvent(event.capture());
        assertThat(event.getValue().fromStatus()).isNull();
        assertThat(event.getValue().toStatus()).isEqualTo(RequestStatus.OPEN);
        assertThat(event.getValue().actorId()).isEqualTo(customer.getId());
    }

    @Test
    void createRejectsInactiveOrUnknownCategory() {
        when(users.findById(customer.getId())).thenReturn(Optional.of(customer));
        when(categories.findByIdAndActiveTrue(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.create(new CurrentUser(customer.getId(), false),
                new CreateServiceRequestRequest("Router down", "The router drops the connection.", 99L, Priority.LOW)))
                .isInstanceOf(BadRequestException.class);
        verify(requests, never()).save(any());
    }

    @Test
    void firstAssignmentMovesOpenToAssignedAndRecordsBothHistories() {
        when(requests.findById(request.getId())).thenReturn(Optional.of(request));
        when(users.findById(otherAdmin.getId())).thenReturn(Optional.of(otherAdmin));

        var response = service.assign(adminActor, request.getId(),
                new AssignmentRequest(otherAdmin.getId(), "Network team", null));

        assertThat(response.status()).isEqualTo(RequestStatus.ASSIGNED);
        assertThat(response.assignee().id()).isEqualTo(otherAdmin.getId());
        ArgumentCaptor<Object> published = ArgumentCaptor.forClass(Object.class);
        verify(events, org.mockito.Mockito.times(2)).publishEvent(published.capture());
        List<Object> all = published.getAllValues();
        assertThat(all.get(0)).isEqualTo(new RequestAssignmentChangedEvent(request.getId(), null, otherAdmin.getId(),
                admin.getId(), "Network team", NOW));
        assertThat(all.get(1)).isEqualTo(new RequestStatusChangedEvent(request.getId(), RequestStatus.OPEN,
                RequestStatus.ASSIGNED, admin.getId(), "Network team", NOW));
    }

    @Test
    void reassignmentKeepsStatusAndRecordsPreviousAssignee() {
        request.assignTo(admin);
        request.changeStatus(RequestStatus.ASSIGNED, NOW);
        request.changeStatus(RequestStatus.IN_PROGRESS, NOW);
        when(requests.findById(request.getId())).thenReturn(Optional.of(request));
        when(users.findById(otherAdmin.getId())).thenReturn(Optional.of(otherAdmin));

        var response = service.assign(adminActor, request.getId(),
                new AssignmentRequest(otherAdmin.getId(), null, null));

        assertThat(response.status()).isEqualTo(RequestStatus.IN_PROGRESS);
        verify(events).publishEvent(new RequestAssignmentChangedEvent(request.getId(), admin.getId(),
                otherAdmin.getId(), admin.getId(), null, NOW));
        verify(events, never()).publishEvent(any(RequestStatusChangedEvent.class));
    }

    @Test
    void cannotAssignCustomerOrInactiveAdministrator() {
        when(requests.findById(request.getId())).thenReturn(Optional.of(request));
        User inactiveAdmin = TestEntities.user(Role.ADMIN);
        inactiveAdmin.deactivate();
        when(users.findById(customer.getId())).thenReturn(Optional.of(customer));
        when(users.findById(inactiveAdmin.getId())).thenReturn(Optional.of(inactiveAdmin));

        assertThatThrownBy(() -> service.assign(adminActor, request.getId(),
                new AssignmentRequest(customer.getId(), null, null))).isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> service.assign(adminActor, request.getId(),
                new AssignmentRequest(inactiveAdmin.getId(), null, null))).isInstanceOf(BadRequestException.class);
        assertThat(request.getAssignee()).isNull();
        verify(events, never()).publishEvent(any());
    }

    @Test
    void cannotAssignTerminalRequestOrSameAssigneeAgain() {
        request.changeStatus(RequestStatus.CANCELLED, NOW);
        when(requests.findById(request.getId())).thenReturn(Optional.of(request));
        assertThatThrownBy(() -> service.assign(adminActor, request.getId(),
                new AssignmentRequest(otherAdmin.getId(), null, null))).isInstanceOf(ConflictException.class);

        ServiceRequest assigned = TestEntities.request(customer);
        assigned.assignTo(otherAdmin);
        assigned.changeStatus(RequestStatus.ASSIGNED, NOW);
        when(requests.findById(assigned.getId())).thenReturn(Optional.of(assigned));
        when(users.findById(otherAdmin.getId())).thenReturn(Optional.of(otherAdmin));
        assertThatThrownBy(() -> service.assign(adminActor, assigned.getId(),
                new AssignmentRequest(otherAdmin.getId(), null, null)))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("already assigned");
    }

    @Test
    void statusChangeFollowsStateMachine() {
        when(requests.findById(request.getId())).thenReturn(Optional.of(request));

        assertThatThrownBy(() -> service.changeStatus(adminActor, request.getId(),
                new StatusChangeRequest(RequestStatus.IN_PROGRESS, null, null)))
                .isInstanceOf(InvalidStatusTransitionException.class);
        assertThatThrownBy(() -> service.changeStatus(adminActor, request.getId(),
                new StatusChangeRequest(RequestStatus.ASSIGNED, null, null)))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("/assignment");

        var cancelled = service.changeStatus(adminActor, request.getId(),
                new StatusChangeRequest(RequestStatus.CANCELLED, "Duplicate", null));
        assertThat(cancelled.status()).isEqualTo(RequestStatus.CANCELLED);
        verify(events).publishEvent(new RequestStatusChangedEvent(request.getId(), RequestStatus.OPEN,
                RequestStatus.CANCELLED, admin.getId(), "Duplicate", NOW));
    }

    @Test
    void staleExpectedVersionIsRejected() {
        when(requests.findById(request.getId())).thenReturn(Optional.of(request));
        assertThatThrownBy(() -> service.changeStatus(adminActor, request.getId(),
                new StatusChangeRequest(RequestStatus.CANCELLED, null, 7L)))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("current version 0");
        assertThat(request.getStatus()).isEqualTo(RequestStatus.OPEN);
    }

    @Test
    void customerLookupIsOwnershipScoped() {
        UUID otherCustomer = UUID.randomUUID();
        when(requests.findByIdAndCustomerId(request.getId(), otherCustomer)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.get(new CurrentUser(otherCustomer, false), request.getId()))
                .isInstanceOf(NotFoundException.class);
        verify(requests, never()).findById(any());
    }
}

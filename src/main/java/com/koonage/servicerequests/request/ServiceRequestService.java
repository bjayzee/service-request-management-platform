package com.koonage.servicerequests.request;

import java.time.Clock;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.koonage.servicerequests.category.Category;
import com.koonage.servicerequests.category.CategoryRepository;
import com.koonage.servicerequests.common.error.BadRequestException;
import com.koonage.servicerequests.common.error.ConflictException;
import com.koonage.servicerequests.common.error.NotFoundException;
import com.koonage.servicerequests.common.security.CurrentUser;
import com.koonage.servicerequests.common.web.PageResponse;
import com.koonage.servicerequests.common.web.SortParser;
import com.koonage.servicerequests.request.dto.AssignmentRequest;
import com.koonage.servicerequests.request.dto.CreateServiceRequestRequest;
import com.koonage.servicerequests.request.dto.ServiceRequestResponse;
import com.koonage.servicerequests.request.dto.StatusChangeRequest;
import com.koonage.servicerequests.request.event.RequestAssignmentChangedEvent;
import com.koonage.servicerequests.request.event.RequestStatusChangedEvent;
import com.koonage.servicerequests.user.User;
import com.koonage.servicerequests.user.UserRepository;

@Service
public class ServiceRequestService {

    /** Public sort field names mapped to entity properties. */
    static final Map<String, String> SORTABLE_FIELDS = Map.of(
            "createdAt", "createdAt",
            "updatedAt", "updatedAt",
            "priority", "priority",
            "status", "status",
            "title", "title");

    private static final String NOT_FOUND = "Service request not found";

    private final ServiceRequestRepository requestRepository;
    private final CategoryRepository categoryRepository;
    private final UserRepository userRepository;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    public ServiceRequestService(ServiceRequestRepository requestRepository, CategoryRepository categoryRepository,
            UserRepository userRepository, ApplicationEventPublisher events, Clock clock) {
        this.requestRepository = requestRepository;
        this.categoryRepository = categoryRepository;
        this.userRepository = userRepository;
        this.events = events;
        this.clock = clock;
    }

    @Transactional
    @PreAuthorize("hasRole('CUSTOMER')")
    public ServiceRequestResponse create(CurrentUser actor, CreateServiceRequestRequest command) {
        User customer = userRepository.findById(actor.id())
                .orElseThrow(() -> new IllegalStateException("Authenticated user no longer exists"));
        Category category = categoryRepository.findByIdAndActiveTrue(command.categoryId())
                .orElseThrow(() -> new BadRequestException("categoryId", "must reference an existing active category"));
        ServiceRequest request = requestRepository.save(new ServiceRequest(command.title(), command.description(),
                category, command.priority(), customer));
        events.publishEvent(new RequestStatusChangedEvent(request.getId(), null, RequestStatus.OPEN, customer.getId(),
                null, clock.instant()));
        requestRepository.flush();
        return ServiceRequestResponse.from(request);
    }

    @Transactional(readOnly = true)
    public PageResponse<ServiceRequestResponse> list(CurrentUser actor, RequestSearchCriteria criteria, int page,
            int size, String sort) {
        Pageable pageable = PageRequest.of(page, size, SortParser.parse(sort, SORTABLE_FIELDS, "id"));
        var results = actor.admin()
                ? requestRepository.searchAll(criteria, pageable)
                : requestRepository.searchOwnedBy(actor.id(), criteria, pageable);
        return PageResponse.from(results.map(ServiceRequestResponse::from));
    }

    @Transactional(readOnly = true)
    public ServiceRequestResponse get(CurrentUser actor, UUID requestId) {
        return ServiceRequestResponse.from(findVisible(actor, requestId));
    }

    /**
     * Throws 404 unless the request exists and the caller may see it (an administrator, or the owning customer).
     * Another customer's request is reported as not found so its existence is not revealed.
     */
    @Transactional(readOnly = true)
    public void ensureVisible(CurrentUser actor, UUID requestId) {
        boolean visible = actor.admin()
                ? requestRepository.existsById(requestId)
                : requestRepository.existsByIdAndCustomerId(requestId, actor.id());
        if (!visible) {
            throw new NotFoundException(NOT_FOUND);
        }
    }

    /**
     * Assigns or reassigns a request to an active administrator. A first assignment also moves the request from
     * OPEN to ASSIGNED; a reassignment leaves the status unchanged. All changes and audit records are atomic.
     */
    @Transactional
    @PreAuthorize("hasRole('ADMIN')")
    public ServiceRequestResponse assign(CurrentUser actor, UUID requestId, AssignmentRequest command) {
        ServiceRequest request = requestRepository.findById(requestId)
                .orElseThrow(() -> new NotFoundException(NOT_FOUND));
        checkExpectedVersion(request, command.expectedVersion());
        if (request.getStatus().isTerminal()) {
            throw new ConflictException("A " + request.getStatus() + " request cannot be assigned.");
        }
        User assignee = userRepository.findById(command.assigneeId())
                .filter(User::isActiveAdmin)
                .orElseThrow(() -> new BadRequestException("assigneeId", "must reference an active administrator"));
        User previous = request.getAssignee();
        if (previous != null && previous.getId().equals(assignee.getId())) {
            throw new ConflictException("The request is already assigned to this administrator.");
        }

        Instant now = clock.instant();
        RequestStatus before = request.getStatus();
        request.assignTo(assignee);
        events.publishEvent(new RequestAssignmentChangedEvent(request.getId(),
                previous == null ? null : previous.getId(), assignee.getId(), actor.id(), command.comment(), now));
        if (before == RequestStatus.OPEN) {
            request.changeStatus(RequestStatus.ASSIGNED, now);
            events.publishEvent(new RequestStatusChangedEvent(request.getId(), before, RequestStatus.ASSIGNED,
                    actor.id(), command.comment(), now));
        }
        requestRepository.flush();
        return ServiceRequestResponse.from(request);
    }

    @Transactional
    @PreAuthorize("hasRole('ADMIN')")
    public ServiceRequestResponse changeStatus(CurrentUser actor, UUID requestId, StatusChangeRequest command) {
        ServiceRequest request = requestRepository.findById(requestId)
                .orElseThrow(() -> new NotFoundException(NOT_FOUND));
        checkExpectedVersion(request, command.expectedVersion());
        RequestStatus before = request.getStatus();
        RequestStatus next = command.status();
        if (before == RequestStatus.OPEN && next == RequestStatus.ASSIGNED) {
            throw new ConflictException(
                    "An OPEN request becomes ASSIGNED by assigning an administrator: use PATCH /api/v1/requests/"
                            + requestId + "/assignment.");
        }
        Instant now = clock.instant();
        request.changeStatus(next, now);
        events.publishEvent(new RequestStatusChangedEvent(request.getId(), before, next, actor.id(),
                command.comment(), now));
        requestRepository.flush();
        return ServiceRequestResponse.from(request);
    }

    private ServiceRequest findVisible(CurrentUser actor, UUID requestId) {
        return (actor.admin()
                ? requestRepository.findById(requestId)
                : requestRepository.findByIdAndCustomerId(requestId, actor.id()))
                .orElseThrow(() -> new NotFoundException(NOT_FOUND));
    }

    private static void checkExpectedVersion(ServiceRequest request, Long expectedVersion) {
        if (expectedVersion != null && !expectedVersion.equals(request.getVersion())) {
            throw new ConflictException("The request has been modified since it was read (current version "
                    + request.getVersion() + "). Reload it and retry.");
        }
    }
}

package com.koonage.servicerequests.request;

import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.UUID;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import com.koonage.servicerequests.common.error.BadRequestException;
import com.koonage.servicerequests.common.security.CurrentUser;
import com.koonage.servicerequests.common.web.PageResponse;
import com.koonage.servicerequests.request.dto.AssignmentRequest;
import com.koonage.servicerequests.request.dto.CreateServiceRequestRequest;
import com.koonage.servicerequests.request.dto.ServiceRequestResponse;
import com.koonage.servicerequests.request.dto.StatusChangeRequest;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

@RestController
@RequestMapping("/api/v1/requests")
@Tag(name = "Service requests", description = "Create, track, assign and process service requests")
public class ServiceRequestController {

    private final ServiceRequestService service;

    public ServiceRequestController(ServiceRequestService service) {
        this.service = service;
    }

    @PostMapping
    @Operation(summary = "Create a service request (CUSTOMER)",
            description = "The request is owned by the authenticated customer and starts in status OPEN.")
    @ApiResponse(responseCode = "201", description = "Request created")
    public ResponseEntity<ServiceRequestResponse> create(@Valid @RequestBody CreateServiceRequestRequest body,
            Authentication authentication) {
        ServiceRequestResponse created = service.create(CurrentUser.from(authentication), body);
        var location = ServletUriComponentsBuilder.fromCurrentRequest().path("/{id}").buildAndExpand(created.id())
                .toUri();
        return ResponseEntity.created(location).body(created);
    }

    @GetMapping
    @Operation(summary = "List service requests",
            description = "Customers see only their own requests; administrators see all. Filters combine with AND.")
    public PageResponse<ServiceRequestResponse> list(
            @RequestParam(required = false) RequestStatus status,
            @RequestParam(required = false) Long categoryId,
            @RequestParam(required = false) Priority priority,
            @RequestParam(required = false) UUID assigneeId,
            @Parameter(description = "Keyword search over title and description (full-text)")
            @RequestParam(required = false) @Size(max = 200) String q,
            @Parameter(description = "Created on or after this date (UTC), e.g. 2026-12-01")
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @Parameter(description = "Created on or before this date (UTC), e.g. 2026-12-17")
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size,
            @Parameter(description = "field[,asc|desc]; field is one of createdAt, updatedAt, priority, status, title")
            @RequestParam(defaultValue = "createdAt,desc") String sort,
            Authentication authentication) {
        if (from != null && to != null && from.isAfter(to)) {
            throw new BadRequestException("from", "must not be after 'to'");
        }
        RequestSearchCriteria criteria = new RequestSearchCriteria(status, categoryId, priority, assigneeId, q,
                from == null ? null : from.atStartOfDay(ZoneOffset.UTC).toInstant(),
                to == null ? null : to.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant());
        return service.list(CurrentUser.from(authentication), criteria, page, size, sort);
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get a service request (owner or ADMIN)")
    @ApiResponse(responseCode = "200", description = "The request")
    @ApiResponse(responseCode = "404", description = "Not found, or owned by another customer")
    public ServiceRequestResponse get(@PathVariable UUID id, Authentication authentication) {
        return service.get(CurrentUser.from(authentication), id);
    }

    @PatchMapping("/{id}/assignment")
    @Operation(summary = "Assign or reassign a request to an administrator (ADMIN)",
            description = "A first assignment moves the request from OPEN to ASSIGNED. Reassignment keeps the status.")
    @ApiResponse(responseCode = "200", description = "Assignment recorded")
    @ApiResponse(responseCode = "404", description = "Request not found")
    @ApiResponse(responseCode = "409", description = "Terminal request, same assignee, or concurrent modification")
    public ServiceRequestResponse assign(@PathVariable UUID id, @Valid @RequestBody AssignmentRequest body,
            Authentication authentication) {
        return service.assign(CurrentUser.from(authentication), id, body);
    }

    @PatchMapping("/{id}/status")
    @Operation(summary = "Change the status of a request (ADMIN)",
            description = "Transitions must follow the lifecycle: OPEN->ASSIGNED|CANCELLED, ASSIGNED->IN_PROGRESS|"
                    + "CANCELLED, IN_PROGRESS->ON_HOLD|RESOLVED, ON_HOLD->IN_PROGRESS, RESOLVED->IN_PROGRESS|CLOSED. "
                    + "OPEN->ASSIGNED happens through the assignment endpoint.")
    @ApiResponse(responseCode = "200", description = "Status changed")
    @ApiResponse(responseCode = "404", description = "Request not found")
    @ApiResponse(responseCode = "409", description = "Transition not allowed, or concurrent modification")
    public ServiceRequestResponse changeStatus(@PathVariable UUID id, @Valid @RequestBody StatusChangeRequest body,
            Authentication authentication) {
        return service.changeStatus(CurrentUser.from(authentication), id, body);
    }

}

package com.koonage.servicerequests.request.dto;

import java.time.Instant;
import java.util.UUID;

import com.koonage.servicerequests.category.CategoryResponse;
import com.koonage.servicerequests.request.Priority;
import com.koonage.servicerequests.request.RequestStatus;
import com.koonage.servicerequests.request.ServiceRequest;
import com.koonage.servicerequests.user.dto.UserSummary;

public record ServiceRequestResponse(
        UUID id,
        String title,
        String description,
        CategoryResponse category,
        Priority priority,
        RequestStatus status,
        UserSummary customer,
        UserSummary assignee,
        long version,
        Instant createdAt,
        Instant updatedAt,
        Instant resolvedAt) {

    public static ServiceRequestResponse from(ServiceRequest request) {
        return new ServiceRequestResponse(
                request.getId(),
                request.getTitle(),
                request.getDescription(),
                CategoryResponse.from(request.getCategory()),
                request.getPriority(),
                request.getStatus(),
                UserSummary.from(request.getCustomer()),
                UserSummary.from(request.getAssignee()),
                request.getVersion(),
                request.getCreatedAt(),
                request.getUpdatedAt(),
                request.getResolvedAt());
    }
}

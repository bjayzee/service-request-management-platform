package com.koonage.servicerequests.dashboard;

import java.util.List;
import java.util.Map;

import com.koonage.servicerequests.request.Priority;
import com.koonage.servicerequests.request.RequestStatus;

/**
 * Aggregates over all requests. pendingTotal + resolvedTotal + cancelledTotal == totalRequests, and the three groups
 * are mutually exclusive.
 */
public record DashboardResponse(
        long totalRequests,
        Map<RequestStatus, Long> countsByStatus,
        long pendingTotal,
        long resolvedTotal,
        long cancelledTotal,
        Map<Priority, Long> countsByPriority,
        List<CategoryCount> countsByCategory) {

    public record CategoryCount(Long categoryId, String categoryName, long total) {
    }
}

package com.koonage.servicerequests.dashboard;

import java.util.EnumMap;
import java.util.Map;
import java.util.Set;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import com.koonage.servicerequests.request.Priority;
import com.koonage.servicerequests.request.RequestStatus;
import com.koonage.servicerequests.request.ServiceRequestRepository;

@Service
public class DashboardService {

    private final ServiceRequestRepository requests;

    public DashboardService(ServiceRequestRepository requests) {
        this.requests = requests;
    }

    /** All aggregates are read from one snapshot (REPEATABLE READ) so the totals always reconcile. */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    @PreAuthorize("hasRole('ADMIN')")
    public DashboardResponse dashboard() {
        Map<RequestStatus, Long> byStatus = new EnumMap<>(RequestStatus.class);
        for (RequestStatus status : RequestStatus.values()) {
            byStatus.put(status, 0L);
        }
        requests.countByStatus().forEach(row -> byStatus.put(row.getStatus(), row.getTotal()));

        Map<Priority, Long> byPriority = new EnumMap<>(Priority.class);
        for (Priority priority : Priority.values()) {
            byPriority.put(priority, 0L);
        }
        requests.countByPriority().forEach(row -> byPriority.put(row.getPriority(), row.getTotal()));

        var byCategory = requests.countByCategory().stream()
                .map(row -> new DashboardResponse.CategoryCount(row.getCategoryId(), row.getCategoryName(),
                        row.getTotal()))
                .toList();

        long total = byStatus.values().stream().mapToLong(Long::longValue).sum();
        return new DashboardResponse(total, byStatus,
                sum(byStatus, RequestStatus.PENDING),
                sum(byStatus, RequestStatus.RESOLVED_GROUP),
                sum(byStatus, RequestStatus.CANCELLED_GROUP),
                byPriority, byCategory);
    }

    private static long sum(Map<RequestStatus, Long> counts, Set<RequestStatus> group) {
        return group.stream().mapToLong(counts::get).sum();
    }
}

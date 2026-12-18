package com.koonage.servicerequests.history;

import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.koonage.servicerequests.common.security.CurrentUser;
import com.koonage.servicerequests.history.dto.AssignmentHistoryResponse;
import com.koonage.servicerequests.history.dto.StatusHistoryResponse;
import com.koonage.servicerequests.request.ServiceRequestService;

@Service
public class HistoryService {

    private final ServiceRequestService requests;
    private final StatusHistoryRepository statusHistory;
    private final AssignmentHistoryRepository assignmentHistory;

    public HistoryService(ServiceRequestService requests, StatusHistoryRepository statusHistory,
            AssignmentHistoryRepository assignmentHistory) {
        this.requests = requests;
        this.statusHistory = statusHistory;
        this.assignmentHistory = assignmentHistory;
    }

    @Transactional(readOnly = true)
    public List<StatusHistoryResponse> statusHistory(CurrentUser actor, UUID requestId) {
        requests.ensureVisible(actor, requestId);
        return statusHistory.findByRequestIdOrderByChangedAtAscIdAsc(requestId).stream()
                .map(StatusHistoryResponse::from).toList();
    }

    @Transactional(readOnly = true)
    public List<AssignmentHistoryResponse> assignmentHistory(CurrentUser actor, UUID requestId) {
        requests.ensureVisible(actor, requestId);
        return assignmentHistory.findByRequestIdOrderByAssignedAtAscIdAsc(requestId).stream()
                .map(AssignmentHistoryResponse::from).toList();
    }
}

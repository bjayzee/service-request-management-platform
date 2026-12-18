package com.koonage.servicerequests.history.dto;

import java.time.Instant;

import com.koonage.servicerequests.history.StatusHistoryEntry;
import com.koonage.servicerequests.request.RequestStatus;
import com.koonage.servicerequests.user.dto.UserSummary;

public record StatusHistoryResponse(Long id, RequestStatus fromStatus, RequestStatus toStatus, UserSummary changedBy,
        String comment, Instant changedAt) {

    public static StatusHistoryResponse from(StatusHistoryEntry entry) {
        return new StatusHistoryResponse(entry.getId(), entry.getFromStatus(), entry.getToStatus(),
                UserSummary.from(entry.getChangedBy()), entry.getComment(), entry.getChangedAt());
    }
}

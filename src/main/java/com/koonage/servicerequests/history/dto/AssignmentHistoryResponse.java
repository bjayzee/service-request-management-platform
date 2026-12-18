package com.koonage.servicerequests.history.dto;

import java.time.Instant;

import com.koonage.servicerequests.history.AssignmentHistoryEntry;
import com.koonage.servicerequests.user.dto.UserSummary;

public record AssignmentHistoryResponse(Long id, UserSummary previousAssignee, UserSummary newAssignee,
        UserSummary assignedBy, String comment, Instant assignedAt) {

    public static AssignmentHistoryResponse from(AssignmentHistoryEntry entry) {
        return new AssignmentHistoryResponse(entry.getId(), UserSummary.from(entry.getPreviousAssignee()),
                UserSummary.from(entry.getNewAssignee()), UserSummary.from(entry.getAssignedBy()), entry.getComment(),
                entry.getAssignedAt());
    }
}

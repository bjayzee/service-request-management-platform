package com.koonage.servicerequests.category;

import java.time.Instant;

import com.koonage.servicerequests.user.dto.UserSummary;

public record CategoryHistoryResponse(Long id, CategoryAction action, String fromValue, String toValue,
        UserSummary changedBy, String comment, Instant changedAt) {

    public static CategoryHistoryResponse from(CategoryHistoryEntry entry) {
        return new CategoryHistoryResponse(entry.getId(), entry.getAction(), entry.getFromValue(),
                entry.getToValue(), UserSummary.from(entry.getChangedBy()), entry.getComment(), entry.getChangedAt());
    }
}

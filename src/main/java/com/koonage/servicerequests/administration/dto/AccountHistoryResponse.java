package com.koonage.servicerequests.administration.dto;

import java.time.Instant;

import com.koonage.servicerequests.administration.AccountAction;
import com.koonage.servicerequests.administration.AccountHistoryEntry;
import com.koonage.servicerequests.user.dto.UserSummary;

public record AccountHistoryResponse(Long id, AccountAction action, String fromValue, String toValue,
        UserSummary changedBy, String comment, Instant changedAt) {

    public static AccountHistoryResponse from(AccountHistoryEntry entry) {
        return new AccountHistoryResponse(entry.getId(), entry.getAction(), entry.getFromValue(),
                entry.getToValue(), UserSummary.from(entry.getChangedBy()), entry.getComment(),
                entry.getChangedAt());
    }
}

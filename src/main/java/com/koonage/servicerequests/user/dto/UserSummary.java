package com.koonage.servicerequests.user.dto;

import java.util.UUID;

import com.koonage.servicerequests.user.User;

/** Minimal user reference embedded in request and history responses. */
public record UserSummary(UUID id, String fullName) {

    public static UserSummary from(User user) {
        return user == null ? null : new UserSummary(user.getId(), user.getFullName());
    }
}

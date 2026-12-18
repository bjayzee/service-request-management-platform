package com.koonage.servicerequests.user.dto;

import java.time.Instant;
import java.util.UUID;

import com.koonage.servicerequests.user.Role;
import com.koonage.servicerequests.user.User;

public record UserResponse(UUID id, String email, String fullName, Role role, boolean active, Instant createdAt) {

    public static UserResponse from(User user) {
        return new UserResponse(user.getId(), user.getEmail(), user.getFullName(), user.getRole(), user.isActive(),
                user.getCreatedAt());
    }
}

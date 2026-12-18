package com.koonage.servicerequests.administration.dto;

import com.koonage.servicerequests.user.Role;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record RoleChangeRequest(
        @Schema(example = "ADMIN") @NotNull Role role,
        @Schema(example = "Joining the support team.") @Size(max = 1000) String comment) {

    public RoleChangeRequest {
        comment = comment == null || comment.isBlank() ? null : comment.strip();
    }
}

package com.koonage.servicerequests.administration.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record ActiveChangeRequest(
        @Schema(example = "false") @NotNull Boolean active,
        @Schema(example = "Left the company.") @Size(max = 1000) String comment) {

    public ActiveChangeRequest {
        comment = comment == null || comment.isBlank() ? null : comment.strip();
    }
}

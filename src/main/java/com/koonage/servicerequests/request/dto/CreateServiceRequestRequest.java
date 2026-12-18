package com.koonage.servicerequests.request.dto;

import com.koonage.servicerequests.request.Priority;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

/** The customer is always the authenticated user; no customer identifier is accepted from the client. */
public record CreateServiceRequestRequest(
        @Schema(example = "Router not connecting") @NotBlank @Size(min = 5, max = 150) String title,
        @Schema(example = "Office router drops connection intermittently.")
        @NotBlank @Size(min = 10, max = 5000) String description,
        @Schema(example = "3") @NotNull @Positive Long categoryId,
        @Schema(example = "HIGH") @NotNull Priority priority) {

    public CreateServiceRequestRequest {
        title = title == null ? null : title.strip();
        description = description == null ? null : description.strip();
    }
}

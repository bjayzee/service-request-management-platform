package com.koonage.servicerequests.category;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** The optional comment is kept in the category history. */
public record CategoryActiveRequest(
        @Schema(example = "false") @NotNull Boolean active,
        @Schema(example = "Merged into Hardware.") @Size(max = 1000) String comment) {

    public CategoryActiveRequest {
        comment = comment == null || comment.isBlank() ? null : comment.strip();
    }
}

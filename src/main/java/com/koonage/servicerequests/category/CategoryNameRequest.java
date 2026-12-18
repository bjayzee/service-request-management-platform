package com.koonage.servicerequests.category;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Body for creating or renaming a category. The optional comment is kept in the category history. */
public record CategoryNameRequest(
        @Schema(example = "Printing") @NotBlank @Size(min = 2, max = 100) String name,
        @Schema(example = "Requested by the facilities team.") @Size(max = 1000) String comment) {

    public CategoryNameRequest {
        name = name == null ? null : name.strip();
        comment = comment == null || comment.isBlank() ? null : comment.strip();
    }
}

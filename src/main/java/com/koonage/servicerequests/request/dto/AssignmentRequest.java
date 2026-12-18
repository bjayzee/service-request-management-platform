package com.koonage.servicerequests.request.dto;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record AssignmentRequest(
        @Schema(description = "An active administrator") @NotNull UUID assigneeId,
        @Schema(example = "Assigned to the network support administrator.") @Size(max = 1000) String comment,
        @Schema(description = "Optional: the request version the client last read. The change is rejected with 409 "
                + "if the request has changed since.") Long expectedVersion) {

    public AssignmentRequest {
        comment = Comments.normalize(comment);
    }
}

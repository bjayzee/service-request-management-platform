package com.koonage.servicerequests.request.dto;

import com.koonage.servicerequests.request.RequestStatus;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record StatusChangeRequest(
        @Schema(example = "IN_PROGRESS") @NotNull RequestStatus status,
        @Schema(example = "Investigation has started.") @Size(max = 1000) String comment,
        @Schema(description = "Optional: the request version the client last read. The change is rejected with 409 "
                + "if the request has changed since.") Long expectedVersion) {

    public StatusChangeRequest {
        comment = Comments.normalize(comment);
    }
}

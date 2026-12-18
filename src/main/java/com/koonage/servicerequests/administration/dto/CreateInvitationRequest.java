package com.koonage.servicerequests.administration.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CreateInvitationRequest(
        @Schema(example = "new.admin@koonage.com") @NotBlank @Email @Size(max = 254) String email) {

    public CreateInvitationRequest {
        email = email == null ? null : email.strip();
    }
}

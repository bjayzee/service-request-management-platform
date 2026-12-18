package com.koonage.servicerequests.administration.dto;

import com.koonage.servicerequests.user.Credentials;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** The e-mail address comes from the invitation; the invitee chooses their own name and password. */
public record AcceptInvitationRequest(
        @NotBlank @Size(max = 200) String invitationToken,
        @Schema(example = "Alex Admin") @NotBlank @Size(max = 120) String fullName,
        @Schema(example = "Str0ngPassw0rd") @NotBlank
        @Pattern(regexp = Credentials.PASSWORD_PATTERN, message = Credentials.PASSWORD_MESSAGE) String password) {

    public AcceptInvitationRequest {
        fullName = fullName == null ? null : fullName.strip();
        invitationToken = invitationToken == null ? null : invitationToken.strip();
    }

    @Override
    public String toString() {
        return "AcceptInvitationRequest[invitationToken=***, fullName=" + fullName + ", password=***]";
    }
}

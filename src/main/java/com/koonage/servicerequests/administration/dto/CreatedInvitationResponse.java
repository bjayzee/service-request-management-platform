package com.koonage.servicerequests.administration.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/** Returned once, when the invitation is created. The token cannot be retrieved again. */
public record CreatedInvitationResponse(
        InvitationResponse invitation,
        @Schema(description = "One-time secret. Share it with the invitee over a trusted channel; they redeem it "
                + "with POST /api/v1/auth/invitations/accept. It is not stored and cannot be shown again.")
        String invitationToken) {

    @Override
    public String toString() {
        return "CreatedInvitationResponse[invitation=" + invitation + ", invitationToken=***]";
    }
}

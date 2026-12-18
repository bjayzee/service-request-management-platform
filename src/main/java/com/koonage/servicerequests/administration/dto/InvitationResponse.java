package com.koonage.servicerequests.administration.dto;

import java.time.Instant;
import java.util.UUID;

import com.koonage.servicerequests.administration.AdminInvitation;
import com.koonage.servicerequests.administration.InvitationStatus;
import com.koonage.servicerequests.user.dto.UserSummary;

public record InvitationResponse(UUID id, String email, InvitationStatus status, UserSummary invitedBy,
        Instant createdAt, Instant expiresAt, Instant acceptedAt, Instant revokedAt) {

    public static InvitationResponse from(AdminInvitation invitation, Instant now) {
        return new InvitationResponse(invitation.getId(), invitation.getEmail(), invitation.statusAt(now),
                UserSummary.from(invitation.getInvitedBy()), invitation.getCreatedAt(), invitation.getExpiresAt(),
                invitation.getAcceptedAt(), invitation.getRevokedAt());
    }
}

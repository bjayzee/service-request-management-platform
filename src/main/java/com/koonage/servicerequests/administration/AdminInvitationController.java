package com.koonage.servicerequests.administration;

import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.koonage.servicerequests.administration.dto.CreateInvitationRequest;
import com.koonage.servicerequests.administration.dto.CreatedInvitationResponse;
import com.koonage.servicerequests.administration.dto.InvitationResponse;
import com.koonage.servicerequests.common.security.CurrentUser;
import com.koonage.servicerequests.common.web.PageResponse;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

@RestController
@RequestMapping("/api/v1/admin/invitations")
@Tag(name = "Administration")
public class AdminInvitationController {

    private final InvitationService service;

    public AdminInvitationController(InvitationService service) {
        this.service = service;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Invite a new administrator (ADMIN)",
            description = "Returns a one-time invitationToken, shown only in this response. Share it with the "
                    + "invitee over a trusted channel; they redeem it with POST /api/v1/auth/invitations/accept. "
                    + "Inviting an address again replaces its open invitation.")
    @ApiResponse(responseCode = "201", description = "Invitation created")
    @ApiResponse(responseCode = "409", description = "An account with this e-mail already exists (promote it instead)")
    public CreatedInvitationResponse invite(@Valid @RequestBody CreateInvitationRequest body,
            Authentication authentication) {
        return service.invite(CurrentUser.from(authentication), body);
    }

    @GetMapping
    @Operation(summary = "List administrator invitations, newest first (ADMIN)")
    public PageResponse<InvitationResponse> list(@RequestParam(required = false) InvitationStatus status,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return service.list(status, page, size);
    }

    @PostMapping("/{id}/revoke")
    @Operation(summary = "Revoke an open invitation (ADMIN)")
    @ApiResponse(responseCode = "200", description = "Invitation revoked")
    @ApiResponse(responseCode = "404", description = "Invitation not found")
    @ApiResponse(responseCode = "409", description = "Invitation already accepted or revoked")
    public InvitationResponse revoke(@PathVariable UUID id, Authentication authentication) {
        return service.revoke(CurrentUser.from(authentication), id);
    }
}

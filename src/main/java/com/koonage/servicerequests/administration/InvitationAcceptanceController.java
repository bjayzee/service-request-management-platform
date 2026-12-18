package com.koonage.servicerequests.administration;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.koonage.servicerequests.administration.dto.AcceptInvitationRequest;
import com.koonage.servicerequests.user.dto.UserResponse;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/v1/auth/invitations")
@Tag(name = "Authentication")
public class InvitationAcceptanceController {

    private final InvitationService service;

    public InvitationAcceptanceController(InvitationService service) {
        this.service = service;
    }

    @PostMapping("/accept")
    @ResponseStatus(HttpStatus.CREATED)
    @SecurityRequirements
    @Operation(summary = "Accept an administrator invitation",
            description = "Creates an ADMIN account for the invited e-mail address with the chosen name and "
                    + "password. Then log in with POST /api/v1/auth/login. Each token can be used once.")
    @ApiResponse(responseCode = "201", description = "Administrator account created")
    @ApiResponse(responseCode = "409", description = "An account with the invited e-mail already exists")
    public UserResponse accept(@Valid @RequestBody AcceptInvitationRequest body) {
        return service.accept(body);
    }
}

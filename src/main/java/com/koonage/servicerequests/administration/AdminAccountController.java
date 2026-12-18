package com.koonage.servicerequests.administration;

import java.util.List;
import java.util.UUID;

import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.koonage.servicerequests.administration.dto.AccountHistoryResponse;
import com.koonage.servicerequests.administration.dto.ActiveChangeRequest;
import com.koonage.servicerequests.administration.dto.RoleChangeRequest;
import com.koonage.servicerequests.common.security.CurrentUser;
import com.koonage.servicerequests.user.dto.UserResponse;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/v1/admin/users")
@Tag(name = "Administration")
public class AdminAccountController {

    private final UserAdministrationService service;

    public AdminAccountController(UserAdministrationService service) {
        this.service = service;
    }

    @PatchMapping("/{id}/role")
    @Operation(summary = "Promote or demote a user (ADMIN)",
            description = "Set role to ADMIN to promote a registered customer, or CUSTOMER to demote an "
                    + "administrator. Takes effect on the user's next request. Setting the current role is a no-op.")
    @ApiResponse(responseCode = "200", description = "Role changed (or already set)")
    @ApiResponse(responseCode = "404", description = "User not found")
    @ApiResponse(responseCode = "409", description = "Own account, last active administrator, or the "
            + "administrator still has open assigned requests")
    public UserResponse changeRole(@PathVariable UUID id, @Valid @RequestBody RoleChangeRequest body,
            Authentication authentication) {
        return service.changeRole(CurrentUser.from(authentication), id, body);
    }

    @PatchMapping("/{id}/active")
    @Operation(summary = "Deactivate or reactivate a user (ADMIN)",
            description = "Deactivation takes effect immediately: access tokens stop working and all refresh "
                    + "tokens are revoked. History is preserved. Setting the current state is a no-op.")
    @ApiResponse(responseCode = "200", description = "State changed (or already set)")
    @ApiResponse(responseCode = "404", description = "User not found")
    @ApiResponse(responseCode = "409", description = "Own account or last active administrator")
    public UserResponse changeActive(@PathVariable UUID id, @Valid @RequestBody ActiveChangeRequest body,
            Authentication authentication) {
        return service.changeActive(CurrentUser.from(authentication), id, body);
    }

    @GetMapping("/{id}/history")
    @Operation(summary = "Account administration history of a user, oldest first (ADMIN)")
    @ApiResponse(responseCode = "200", description = "Account history")
    @ApiResponse(responseCode = "404", description = "User not found")
    public List<AccountHistoryResponse> history(@PathVariable UUID id) {
        return service.history(id);
    }
}

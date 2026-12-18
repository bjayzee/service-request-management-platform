package com.koonage.servicerequests.auth;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.koonage.servicerequests.auth.dto.LoginRequest;
import com.koonage.servicerequests.auth.dto.RefreshTokenRequest;
import com.koonage.servicerequests.auth.dto.RegisterRequest;
import com.koonage.servicerequests.auth.dto.TokenResponse;
import com.koonage.servicerequests.common.security.CurrentUser;
import com.koonage.servicerequests.user.dto.UserResponse;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/v1/auth")
@Tag(name = "Authentication", description = "Registration, login and token lifecycle")
public class AuthController {

    private final AuthService authService;

    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    @SecurityRequirements
    @Operation(summary = "Register a customer account",
            description = "Always creates a CUSTOMER account; any role supplied by the client is ignored.")
    @ApiResponse(responseCode = "201", description = "Account created")
    @ApiResponse(responseCode = "409", description = "E-mail address already registered")
    public UserResponse register(@Valid @RequestBody RegisterRequest request) {
        return authService.register(request);
    }

    @PostMapping("/login")
    @SecurityRequirements
    @Operation(summary = "Log in and obtain an access token and a refresh token")
    @ApiResponse(responseCode = "200", description = "Authenticated")
    @ApiResponse(responseCode = "401", description = "Invalid credentials or inactive account")
    @ApiResponse(responseCode = "429", description = "Too many login attempts")
    public TokenResponse login(@Valid @RequestBody LoginRequest request, HttpServletRequest servletRequest) {
        return authService.login(request, servletRequest.getRemoteAddr());
    }

    @PostMapping("/refresh")
    @SecurityRequirements
    @Operation(summary = "Rotate a refresh token",
            description = "Returns a new access token and a new refresh token. Each refresh token is single-use; "
                    + "presenting a used token again revokes the whole session.")
    @ApiResponse(responseCode = "200", description = "Tokens rotated")
    @ApiResponse(responseCode = "401", description = "Refresh token invalid, expired, revoked or reused")
    public TokenResponse refresh(@Valid @RequestBody RefreshTokenRequest request) {
        return authService.refresh(request.refreshToken());
    }

    @PostMapping("/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Log out", description = "Revokes the session (refresh-token family) of the given token.")
    @ApiResponse(responseCode = "204", description = "Session revoked")
    public void logout(@Valid @RequestBody RefreshTokenRequest request, Authentication authentication) {
        authService.logout(request.refreshToken(), CurrentUser.from(authentication).id());
    }
}

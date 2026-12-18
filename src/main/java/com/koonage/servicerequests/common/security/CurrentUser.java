package com.koonage.servicerequests.common.security;

import java.util.UUID;

import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.jwt.Jwt;

/**
 * The authenticated caller, derived only from the validated access token and the user's current database role.
 * Client-supplied identifiers are never used as an authority source.
 */
public record CurrentUser(UUID id, boolean admin) {

    public static final String ROLE_ADMIN = "ROLE_ADMIN";
    public static final String ROLE_CUSTOMER = "ROLE_CUSTOMER";

    public static CurrentUser from(Authentication authentication) {
        if (authentication == null || !(authentication.getPrincipal() instanceof Jwt jwt)) {
            throw new IllegalStateException("No JWT-authenticated user in the security context");
        }
        boolean admin = authentication.getAuthorities().stream()
                .anyMatch(authority -> ROLE_ADMIN.equals(authority.getAuthority()));
        return new CurrentUser(UUID.fromString(jwt.getSubject()), admin);
    }
}

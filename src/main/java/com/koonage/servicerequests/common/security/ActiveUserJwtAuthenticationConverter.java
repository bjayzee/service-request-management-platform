package com.koonage.servicerequests.common.security;

import java.util.List;
import java.util.UUID;

import org.springframework.core.convert.converter.Converter;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.InvalidBearerTokenException;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

/**
 * Turns a validated JWT into an authentication whose authority comes from the user's current database record, so
 * a deactivated account or changed role takes effect immediately rather than when the token expires.
 * <p>
 * Created by {@link SecurityConfig} rather than registered as a bean, so Spring MVC does not pick it up as a
 * general-purpose type converter.
 */
public class ActiveUserJwtAuthenticationConverter implements Converter<Jwt, AbstractAuthenticationToken> {

    private final PrincipalLookup principalLookup;

    public ActiveUserJwtAuthenticationConverter(PrincipalLookup principalLookup) {
        this.principalLookup = principalLookup;
    }

    @Override
    public AbstractAuthenticationToken convert(Jwt jwt) {
        UUID userId;
        try {
            userId = UUID.fromString(jwt.getSubject());
        }
        catch (IllegalArgumentException | NullPointerException ex) {
            throw new InvalidBearerTokenException("Invalid token subject");
        }
        String role = principalLookup.findActiveRole(userId)
                .orElseThrow(() -> new InvalidBearerTokenException("User account is not active"));
        return new JwtAuthenticationToken(jwt, List.of(new SimpleGrantedAuthority("ROLE_" + role)), userId.toString());
    }
}

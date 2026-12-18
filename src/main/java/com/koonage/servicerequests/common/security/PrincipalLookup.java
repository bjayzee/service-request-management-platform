package com.koonage.servicerequests.common.security;

import java.util.Optional;
import java.util.UUID;

/** Resolves the current role of an active user; implemented by the user module. */
public interface PrincipalLookup {

    /** @return the role name (for example {@code ADMIN}) if the user exists and is active, otherwise empty. */
    Optional<String> findActiveRole(UUID userId);
}

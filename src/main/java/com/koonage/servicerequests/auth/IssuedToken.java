package com.koonage.servicerequests.auth;

import java.time.Instant;

record IssuedToken(String value, Instant expiresAt) {
}

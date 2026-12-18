package com.koonage.servicerequests.auth.dto;

import java.time.Instant;

public record TokenResponse(
        String tokenType,
        String accessToken,
        Instant accessTokenExpiresAt,
        String refreshToken,
        Instant refreshTokenExpiresAt) {

    @Override
    public String toString() {
        return "TokenResponse[accessToken=***, refreshToken=***]";
    }
}

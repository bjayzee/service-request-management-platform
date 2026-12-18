package com.koonage.servicerequests.auth;

import com.koonage.servicerequests.common.error.UnauthorizedException;

public class InvalidRefreshTokenException extends UnauthorizedException {

    public InvalidRefreshTokenException() {
        super("The refresh token is invalid, expired or revoked. Log in again.");
    }
}

package com.koonage.servicerequests.common.security;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

@Validated
@ConfigurationProperties("app.security")
public record SecurityProperties(
        @DefaultValue("12") @Min(4) @Max(31) int bcryptStrength,
        @Valid @DefaultValue LoginRateLimit loginRateLimit) {

    public record LoginRateLimit(
            @DefaultValue("20") @Min(1) int maxAttemptsPerIp,
            @DefaultValue("5") @Min(1) int maxFailuresPerAccount,
            @DefaultValue("15m") @NotNull Duration window) {
    }
}

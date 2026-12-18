package com.koonage.servicerequests.user;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties("app.bootstrap.admin")
public record AdminBootstrapProperties(String email, String password,
        @DefaultValue("Platform Administrator") String fullName) {

    boolean isConfigured() {
        return email != null && !email.isBlank() && password != null && !password.isBlank();
    }
}

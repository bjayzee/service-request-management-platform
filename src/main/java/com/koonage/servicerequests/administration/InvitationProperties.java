package com.koonage.servicerequests.administration;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties("app.invitations")
public record InvitationProperties(@DefaultValue("72h") Duration ttl) {
}

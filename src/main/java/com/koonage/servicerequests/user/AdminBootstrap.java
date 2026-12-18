package com.koonage.servicerequests.user;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Provisions the initial administrator from environment configuration (ADMIN_BOOTSTRAP_EMAIL and
 * ADMIN_BOOTSTRAP_PASSWORD). Idempotent: an existing account is never modified. Public registration can never
 * create an ADMIN account; this is the only provisioning path in the first release.
 */
@Component
public class AdminBootstrap implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(AdminBootstrap.class);

    private final AdminBootstrapProperties properties;
    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    public AdminBootstrap(AdminBootstrapProperties properties, UserRepository userRepository,
            PasswordEncoder passwordEncoder) {
        this.properties = properties;
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (!properties.isConfigured()) {
            log.info("Administrator bootstrap not configured; skipping");
            return;
        }
        String email = Credentials.normalizeEmail(properties.email());
        var existing = userRepository.findByEmail(email);
        if (existing.isPresent()) {
            if (existing.get().getRole() != Role.ADMIN) {
                log.warn("Bootstrap administrator e-mail belongs to a non-admin account; it was not changed");
            }
            return;
        }
        if (!Credentials.meetsPolicy(properties.password())) {
            throw new IllegalStateException("ADMIN_BOOTSTRAP_PASSWORD does not meet the password policy: "
                    + Credentials.PASSWORD_MESSAGE);
        }
        userRepository.save(new User(email, passwordEncoder.encode(properties.password()),
                properties.fullName().strip(), Role.ADMIN));
        log.info("Bootstrap administrator account created");
    }
}

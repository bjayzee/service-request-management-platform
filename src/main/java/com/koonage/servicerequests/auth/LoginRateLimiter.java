package com.koonage.servicerequests.auth;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

import org.springframework.stereotype.Component;

import com.koonage.servicerequests.common.error.TooManyRequestsException;
import com.koonage.servicerequests.common.security.SecurityProperties;

/**
 * Fixed-window login throttling by client IP (all attempts) and by account (failed attempts). State is kept in
 * memory, so limits apply per application instance; a shared store would be needed behind a load balancer.
 */
@Component
public class LoginRateLimiter {

    private static final int PRUNE_THRESHOLD = 10_000;

    private final ConcurrentMap<String, Window> windows = new ConcurrentHashMap<>();
    private final SecurityProperties.LoginRateLimit limits;
    private final Clock clock;

    public LoginRateLimiter(SecurityProperties properties, Clock clock) {
        this.limits = properties.loginRateLimit();
        this.clock = clock;
    }

    /** Counts this attempt against the IP and rejects it if either limit has been reached. */
    public void checkAllowed(String clientIp, String email) {
        Instant now = clock.instant();
        pruneIfLarge(now);
        Window ip = windows.compute(ipKey(clientIp), (key, w) -> isLive(w, now) ? w.increment() : new Window(now, 1));
        if (ip.count() > limits.maxAttemptsPerIp()) {
            throw tooMany(ip, now);
        }
        Window account = windows.get(accountKey(email));
        if (isLive(account, now) && account.count() >= limits.maxFailuresPerAccount()) {
            throw tooMany(account, now);
        }
    }

    public void recordFailure(String email) {
        Instant now = clock.instant();
        windows.compute(accountKey(email), (key, w) -> isLive(w, now) ? w.increment() : new Window(now, 1));
    }

    public void recordSuccess(String email) {
        windows.remove(accountKey(email));
    }

    private boolean isLive(Window window, Instant now) {
        return window != null && now.isBefore(window.start().plus(limits.window()));
    }

    private TooManyRequestsException tooMany(Window window, Instant now) {
        Duration retryAfter = Duration.between(now, window.start().plus(limits.window()));
        return new TooManyRequestsException("Too many login attempts. Try again later.", retryAfter);
    }

    private void pruneIfLarge(Instant now) {
        if (windows.size() > PRUNE_THRESHOLD) {
            windows.entrySet().removeIf(entry -> !isLive(entry.getValue(), now));
        }
    }

    private static String ipKey(String ip) {
        return "ip:" + ip;
    }

    private static String accountKey(String email) {
        return "account:" + email;
    }

    private record Window(Instant start, int count) {
        Window increment() {
            return new Window(start, count + 1);
        }
    }
}

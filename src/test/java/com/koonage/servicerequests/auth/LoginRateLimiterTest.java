package com.koonage.servicerequests.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

import org.junit.jupiter.api.Test;

import com.koonage.servicerequests.common.error.TooManyRequestsException;
import com.koonage.servicerequests.common.security.SecurityProperties;

class LoginRateLimiterTest {

    private final MutableClock clock = new MutableClock(Instant.parse("2026-12-17T12:00:00Z"));
    private final LoginRateLimiter limiter = new LoginRateLimiter(
            new SecurityProperties(4, new SecurityProperties.LoginRateLimit(3, 2, Duration.ofMinutes(15))), clock);

    @Test
    void blocksAnAccountAfterTooManyFailuresUntilTheWindowEnds() {
        limiter.checkAllowed("10.0.0.1", "a@example.com");
        limiter.recordFailure("a@example.com");
        limiter.checkAllowed("10.0.0.2", "a@example.com");
        limiter.recordFailure("a@example.com");

        assertThatThrownBy(() -> limiter.checkAllowed("10.0.0.3", "a@example.com"))
                .isInstanceOfSatisfying(TooManyRequestsException.class,
                        ex -> assertThat(ex.getRetryAfter()).isPositive().isLessThanOrEqualTo(Duration.ofMinutes(15)));

        clock.advance(Duration.ofMinutes(16));
        assertThatCode(() -> limiter.checkAllowed("10.0.0.4", "a@example.com")).doesNotThrowAnyException();
    }

    @Test
    void successfulLoginResetsTheAccountCounter() {
        limiter.recordFailure("b@example.com");
        limiter.recordSuccess("b@example.com");
        limiter.recordFailure("b@example.com");
        assertThatCode(() -> limiter.checkAllowed("10.0.0.9", "b@example.com")).doesNotThrowAnyException();
    }

    @Test
    void blocksAnIpAfterTooManyAttemptsAcrossAccounts() {
        limiter.checkAllowed("10.0.0.5", "c1@example.com");
        limiter.checkAllowed("10.0.0.5", "c2@example.com");
        limiter.checkAllowed("10.0.0.5", "c3@example.com");
        assertThatThrownBy(() -> limiter.checkAllowed("10.0.0.5", "c4@example.com"))
                .isInstanceOf(TooManyRequestsException.class);
        assertThatCode(() -> limiter.checkAllowed("10.0.0.6", "c4@example.com")).doesNotThrowAnyException();
    }

    static final class MutableClock extends Clock {
        private Instant now;

        MutableClock(Instant now) {
            this.now = now;
        }

        void advance(Duration duration) {
            now = now.plus(duration);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }
}

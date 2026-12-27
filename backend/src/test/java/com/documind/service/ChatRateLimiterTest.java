/*
 * Verifies per-user fixed-window request accounting and retry timing for chat limits.
 */
package com.documind.service;

import com.documind.config.ChatRateLimitProperties;
import com.documind.exception.RateLimitException;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ChatRateLimiterTest {
    // Allows only the configured number of requests per user during a window.
    @Test
    void limitsRequestsIndependentlyPerUser() {
        MutableClock clock = new MutableClock(Instant.parse("2026-12-27T00:00:00Z"));
        ChatRateLimiter limiter = new ChatRateLimiter(
                new ChatRateLimitProperties(2, Duration.ofSeconds(60)), clock);

        limiter.check(1);
        limiter.check(1);
        limiter.check(2);

        assertThatThrownBy(() -> limiter.check(1))
                .isInstanceOfSatisfying(RateLimitException.class,
                        exception -> assertThat(exception.getRetryAfterSeconds()).isEqualTo(60));
    }

    // Resets a user's count after the configured window expires.
    @Test
    void allowsRequestsAfterWindowExpires() {
        MutableClock clock = new MutableClock(Instant.parse("2026-12-27T00:00:00Z"));
        ChatRateLimiter limiter = new ChatRateLimiter(
                new ChatRateLimitProperties(1, Duration.ofSeconds(30)), clock);

        limiter.check(1);
        clock.advance(Duration.ofSeconds(30));
        limiter.check(1);
    }

    private static final class MutableClock extends Clock {
        private Instant instant;

        // Creates a mutable clock with the provided starting instant.
        private MutableClock(Instant instant) { this.instant = instant; }

        // Advances the clock for window expiry checks.
        private void advance(Duration duration) { instant = instant.plus(duration); }

        // Returns the controlled instant.
        @Override public Instant instant() { return instant; }

        // Returns UTC as the zone for this test clock.
        @Override public ZoneId getZone() { return ZoneId.of("UTC"); }

        // Returns this clock because tests use a single fixed zone.
        @Override public Clock withZone(ZoneId zone) { return this; }
    }
}

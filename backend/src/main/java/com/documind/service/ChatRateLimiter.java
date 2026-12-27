/*
 * Enforces a thread-safe fixed-window chat request limit per authenticated user.
 */
package com.documind.service;

import com.documind.config.ChatRateLimitProperties;
import com.documind.exception.RateLimitException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

@Component
public class ChatRateLimiter {
    private final ChatRateLimitProperties properties;
    private final Clock clock;
    private final ConcurrentHashMap<Long, Window> windows = new ConcurrentHashMap<>();

    // Creates a limiter using the system clock.
    @Autowired
    public ChatRateLimiter(ChatRateLimitProperties properties) {
        this(properties, Clock.systemUTC());
    }

    // Creates a limiter with an injectable clock for deterministic tests.
    ChatRateLimiter(ChatRateLimitProperties properties, Clock clock) {
        this.properties = properties;
        this.clock = clock;
    }

    // Reserves one request for the user or raises a rate limit exception.
    public void check(long userId) {
        long now = clock.millis();
        long windowMillis = properties.window().toMillis();
        if (properties.maxRequests() < 1 || windowMillis < 1) {
            throw new IllegalStateException("Chat rate limit settings must be positive.");
        }
        Window window = windows.compute(userId, (id, current) -> {
            if (current == null || now >= current.startedAt + windowMillis) {
                return new Window(now, new AtomicInteger(1));
            }
            current.count.incrementAndGet();
            return current;
        });
        if (window.count.get() > properties.maxRequests()) {
            long remaining = Math.max(1, (window.startedAt + windowMillis - now + 999) / 1000);
            throw new RateLimitException(remaining);
        }
        if (windows.size() > 10_000) {
            windows.entrySet().removeIf(entry -> now >= entry.getValue().startedAt + windowMillis);
        }
    }

    private record Window(long startedAt, AtomicInteger count) { }
}

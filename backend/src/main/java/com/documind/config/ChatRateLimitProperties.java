/*
 * Binds the per-user chat request limit and its rolling time window.
 */
package com.documind.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

@ConfigurationProperties(prefix = "documind.chat.rate-limit")
public record ChatRateLimitProperties(int maxRequests, Duration window) { }

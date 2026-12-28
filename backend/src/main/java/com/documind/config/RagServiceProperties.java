/*
 * Binds the RAG service URL, internal token, and outbound request timeouts.
 */
package com.documind.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

@ConfigurationProperties(prefix = "documind.rag")
public record RagServiceProperties(String baseUrl, String serviceToken, Duration connectTimeout,
                                   Duration queryTimeout, Duration healthTimeout, Duration ingestionTimeout) { }

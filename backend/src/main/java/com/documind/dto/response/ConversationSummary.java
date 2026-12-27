/*
 * Provides the compact conversation metadata used to populate a user's
 * conversation history list.
 */
package com.documind.dto.response;

import java.time.Instant;

/* Carries the identifier, display title, and last activity time of a conversation. */
public record ConversationSummary(Long id, String title, Instant createdAt, Instant updatedAt) { }

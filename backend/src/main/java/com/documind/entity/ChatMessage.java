/*
 * Stores one user or assistant message and its grounding or blocking outcome
 * within a conversation.
 */
package com.documind.entity;

import com.documind.enums.MessageRole;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.Objects;

@Entity
@Table(name = "chat_messages")
public class ChatMessage {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "conversation_id", nullable = false, updatable = false)
    private Conversation conversation;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 10)
    private MessageRole role;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String content;

    @Column
    private Boolean grounded;

    @Column
    private Boolean blocked;

    @Column(length = 64)
    private String reason;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false, columnDefinition = "DATETIME(6)")
    private Instant createdAt;

    // Provides the no-argument constructor required by JPA entity materialization.
    protected ChatMessage() { }

    // Creates a message with role-specific assistant outcome metadata.
    public ChatMessage(Conversation conversation, MessageRole role, String content,
                       Boolean grounded, Boolean blocked, String reason) {
        this.conversation = Objects.requireNonNull(conversation, "conversation");
        this.role = Objects.requireNonNull(role, "role");
        this.content = Objects.requireNonNull(content, "content");
        if (role == MessageRole.USER && (grounded != null || blocked != null || reason != null)) {
            throw new IllegalArgumentException("User messages cannot include assistant outcome metadata.");
        }
        if (role == MessageRole.ASSISTANT && (grounded == null || blocked == null)) {
            throw new IllegalArgumentException("Assistant messages require grounded and blocked outcomes.");
        }
        this.grounded = grounded;
        this.blocked = blocked;
        this.reason = reason;
    }

    // Returns the message identifier.
    public Long getId() { return id; }

    // Returns the parent conversation.
    public Conversation getConversation() { return conversation; }

    // Returns whether the author is the user or assistant.
    public MessageRole getRole() { return role; }

    // Returns the message text.
    public String getContent() { return content; }

    // Returns the assistant grounding result, or null for a user message.
    public Boolean getGrounded() { return grounded; }

    // Returns the assistant blocking result, or null for a user message.
    public Boolean getBlocked() { return blocked; }

    // Returns the machine-readable fallback reason when present.
    public String getReason() { return reason; }

    // Returns when this message was created.
    public Instant getCreatedAt() { return createdAt; }
}

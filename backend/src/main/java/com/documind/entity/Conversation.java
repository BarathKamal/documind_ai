/*
 * Represents a persistent chat session owned by one user and containing an
 * ordered collection of messages.
 */
package com.documind.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.Instant;
import java.util.Objects;

@Entity
@Table(name = "conversations")
public class Conversation {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false, updatable = false)
    private User user;

    @Column(nullable = false, length = 160)
    private String title;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false, columnDefinition = "DATETIME(6)")
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false, columnDefinition = "DATETIME(6)")
    private Instant updatedAt;

    // Provides the no-argument constructor required by JPA entity materialization.
    protected Conversation() { }

    // Creates a conversation with its immutable owner and initial display title.
    public Conversation(User user, String title) {
        this.user = Objects.requireNonNull(user, "user");
        this.title = Objects.requireNonNull(title, "title");
    }

    // Returns the generated conversation identifier.
    public Long getId() { return id; }

    // Returns the user who owns this conversation.
    public User getUser() { return user; }

    // Returns the display title derived from the opening question.
    public String getTitle() { return title; }

    // Returns when this conversation was created.
    public Instant getCreatedAt() { return createdAt; }

    // Returns the latest conversation activity time.
    public Instant getUpdatedAt() { return updatedAt; }
}

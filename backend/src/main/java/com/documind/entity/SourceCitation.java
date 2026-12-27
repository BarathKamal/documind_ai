/*
 * Preserves citation metadata and a source-name snapshot for one assistant
 * message, even when the referenced document is later removed.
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
import com.documind.enums.MessageRole;

import java.time.Instant;
import java.util.Objects;

@Entity
@Table(name = "source_citations")
public class SourceCitation {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "message_id", nullable = false, updatable = false)
    private ChatMessage message;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "document_id")
    private Document document;

    @Column(name = "document_name", nullable = false, length = 255)
    private String documentName;

    @Column
    private Integer page;

    @Column(name = "chunk_id", nullable = false, length = 128)
    private String chunkId;

    @Column
    private Double score;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false, columnDefinition = "DATETIME(6)")
    private Instant createdAt;

    // Provides the no-argument constructor required by JPA entity materialization.
    protected SourceCitation() { }

    // Creates a citation with retained source metadata and optional live document reference.
    public SourceCitation(ChatMessage message, Document document, String documentName,
                          Integer page, String chunkId, Double score) {
        this.message = Objects.requireNonNull(message, "message");
        if (message.getRole() != MessageRole.ASSISTANT) {
            throw new IllegalArgumentException("Citations can only be attached to assistant messages.");
        }
        this.document = document;
        this.documentName = Objects.requireNonNull(documentName, "documentName");
        this.chunkId = Objects.requireNonNull(chunkId, "chunkId");
        if (page != null && page < 1) {
            throw new IllegalArgumentException("Citation page must be one-based.");
        }
        this.page = page;
        this.score = score;
    }

    // Returns the citation identifier.
    public Long getId() { return id; }

    // Returns the assistant message supported by this citation.
    public ChatMessage getMessage() { return message; }

    // Returns the live document reference, or null after document deletion.
    public Document getDocument() { return document; }

    // Returns the retained filename snapshot.
    public String getDocumentName() { return documentName; }

    // Returns the one-based PDF page, or null when unavailable.
    public Integer getPage() { return page; }

    // Returns the stable vector-store chunk identifier.
    public String getChunkId() { return chunkId; }

    // Returns the normalized retrieval score when available.
    public Double getScore() { return score; }

    // Returns when this citation was created.
    public Instant getCreatedAt() { return createdAt; }
}

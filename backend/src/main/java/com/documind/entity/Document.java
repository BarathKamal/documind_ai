package com.documind.entity;

import com.documind.enums.DocumentStatus;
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
import org.hibernate.annotations.UpdateTimestamp;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.Objects;

@Entity
@Table(name = "documents")
public class Document {

    public static final long MAX_SIZE_BYTES = 10_485_760L;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false, updatable = false)
    private User user;

    @Column(nullable = false, length = 255)
    private String filename;

    @Column(name = "mime_type", nullable = false, length = 100)
    private String mimeType;

    @Column(name = "size_bytes", nullable = false)
    private long sizeBytes;

    @Column(name = "storage_key", nullable = false, length = 255)
    private String storageKey;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 16)
    private DocumentStatus status = DocumentStatus.PROCESSING;

    @Column(name = "deletion_pending", nullable = false)
    private boolean deletionPending;

    @Column(name = "chunk_count", nullable = false)
    private int chunkCount;

    @Column(name = "failure_reason", length = 255)
    private String failureReason;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false, columnDefinition = "DATETIME(6)")
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false, columnDefinition = "DATETIME(6)")
    private Instant updatedAt;

    protected Document() {
    }

    public Document(User user, String filename, String mimeType, long sizeBytes, String storageKey) {
        if (sizeBytes < 1 || sizeBytes > MAX_SIZE_BYTES) {
            throw new IllegalArgumentException("Document size must be between 1 byte and 10 MB.");
        }
        this.user = Objects.requireNonNull(user, "user");
        this.filename = Objects.requireNonNull(filename, "filename");
        this.mimeType = Objects.requireNonNull(mimeType, "mimeType");
        this.sizeBytes = sizeBytes;
        this.storageKey = Objects.requireNonNull(storageKey, "storageKey");
    }

    public void markReady(int chunkCount) {
        if (chunkCount < 0) {
            throw new IllegalArgumentException("Chunk count must be nonnegative.");
        }
        this.status = DocumentStatus.READY;
        this.chunkCount = chunkCount;
        this.failureReason = null;
    }

    public void markFailed(String safeFailureReason) {
        this.status = DocumentStatus.FAILED;
        this.chunkCount = 0;
        this.failureReason = safeFailureReason;
    }

    public void markDeletionPending() {
        this.deletionPending = true;
    }

    public Long getId() {
        return id;
    }

    public User getUser() {
        return user;
    }

    public String getFilename() {
        return filename;
    }

    public String getMimeType() {
        return mimeType;
    }

    public long getSizeBytes() {
        return sizeBytes;
    }

    public String getStorageKey() {
        return storageKey;
    }

    public DocumentStatus getStatus() {
        return status;
    }

    public boolean isDeletionPending() {
        return deletionPending;
    }

    public int getChunkCount() {
        return chunkCount;
    }

    public String getFailureReason() {
        return failureReason;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}

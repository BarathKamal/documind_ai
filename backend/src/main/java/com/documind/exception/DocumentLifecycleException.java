package com.documind.exception;

public class DocumentLifecycleException extends RuntimeException {

    public enum Kind {
        NOT_FOUND, PROCESSING_CONFLICT, STORAGE_FAILURE, RAG_UNAVAILABLE, RAG_TIMEOUT, RAG_REJECTED
    }

    private final Kind kind;

    public DocumentLifecycleException(Kind kind) {
        super("Document operation failed: " + kind.name());
        this.kind = kind;
    }

    public Kind getKind() {
        return kind;
    }
}

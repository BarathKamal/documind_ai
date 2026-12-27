/*
 * Represents safe chat request failures such as missing ownership or document state conflicts.
 */
package com.documind.exception;

public class ChatResourceException extends RuntimeException {
    public enum Kind { NOT_FOUND, DOCUMENT_NOT_READY }
    private final Kind kind;

    // Creates a chat failure with a stable public classification.
    public ChatResourceException(Kind kind) {
        super(kind.name());
        this.kind = kind;
    }

    // Returns the public failure category.
    public Kind getKind() { return kind; }
}

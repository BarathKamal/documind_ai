package com.documind.exception;

public class InvalidFileException extends RuntimeException {

    public enum Kind { INVALID, TOO_LARGE, UNSUPPORTED }

    private final Kind kind;

    public InvalidFileException(Kind kind, String message) {
        super(message);
        this.kind = kind;
    }

    public Kind getKind() {
        return kind;
    }
}

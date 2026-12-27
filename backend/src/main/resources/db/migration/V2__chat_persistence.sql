-- Adds user-owned conversations, ordered chat messages, and retained source citation snapshots.
CREATE TABLE conversations (
    id BIGINT NOT NULL AUTO_INCREMENT,
    user_id BIGINT NOT NULL,
    title VARCHAR(160) NOT NULL,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT fk_conversations_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE RESTRICT,
    INDEX idx_conversations_user_updated (user_id, updated_at, id)
) ENGINE=InnoDB DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_as_cs;

CREATE TABLE chat_messages (
    id BIGINT NOT NULL AUTO_INCREMENT,
    conversation_id BIGINT NOT NULL,
    role VARCHAR(10) NOT NULL,
    content TEXT NOT NULL,
    grounded BOOLEAN NULL,
    blocked BOOLEAN NULL,
    reason VARCHAR(64) NULL,
    created_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT fk_chat_messages_conversation FOREIGN KEY (conversation_id)
        REFERENCES conversations(id) ON DELETE CASCADE,
    CONSTRAINT chk_chat_messages_role CHECK (role IN ('USER', 'ASSISTANT')),
    CONSTRAINT chk_chat_messages_outcome CHECK (
        (role = 'USER' AND grounded IS NULL AND blocked IS NULL AND reason IS NULL)
        OR (role = 'ASSISTANT' AND grounded IS NOT NULL AND blocked IS NOT NULL)
    ),
    INDEX idx_chat_messages_conversation_created (conversation_id, created_at, id)
) ENGINE=InnoDB DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_as_cs;

CREATE TABLE source_citations (
    id BIGINT NOT NULL AUTO_INCREMENT,
    message_id BIGINT NOT NULL,
    document_id BIGINT NULL,
    document_name VARCHAR(255) NOT NULL,
    page INT NULL,
    chunk_id VARCHAR(128) NOT NULL,
    score DOUBLE NULL,
    created_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT fk_source_citations_message FOREIGN KEY (message_id)
        REFERENCES chat_messages(id) ON DELETE CASCADE,
    CONSTRAINT fk_source_citations_document FOREIGN KEY (document_id)
        REFERENCES documents(id) ON DELETE SET NULL,
    CONSTRAINT chk_source_citations_page CHECK (page IS NULL OR page >= 1),
    CONSTRAINT uq_source_citations_message_chunk UNIQUE (message_id, chunk_id),
    INDEX idx_source_citations_message (message_id)
) ENGINE=InnoDB DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_as_cs;

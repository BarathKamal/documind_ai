/*
 * Provides ordered message retrieval through an explicitly owner-scoped
 * conversation lookup.
 */
package com.documind.repository;

import com.documind.entity.ChatMessage;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ChatMessageRepository extends JpaRepository<ChatMessage, Long> {
    // Retrieves messages in deterministic timestamp and identifier order for an owned conversation.
    List<ChatMessage> findAllByConversation_IdAndConversation_User_IdOrderByCreatedAtAscIdAsc(
            Long conversationId, Long userId, Pageable pageable);
}

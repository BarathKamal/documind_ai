/*
 * Provides ordered message retrieval through an explicitly owner-scoped
 * conversation lookup.
 */
package com.documind.repository;

import com.documind.entity.ChatMessage;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ChatMessageRepository extends JpaRepository<ChatMessage, Long> {
    // Retrieves messages in deterministic timestamp and identifier order for an owned conversation.
    Page<ChatMessage> findAllByConversation_IdAndConversation_User_IdOrderByCreatedAtAscIdAsc(
            Long conversationId, Long userId, Pageable pageable);

    // Loads the newest bounded history context for an owned conversation.
    java.util.List<ChatMessage> findTop10ByConversation_IdAndConversation_User_IdOrderByCreatedAtDescIdDesc(
            Long conversationId, Long userId);
}

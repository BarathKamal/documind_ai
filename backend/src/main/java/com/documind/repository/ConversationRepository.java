/*
 * Provides conversation persistence and history-list queries scoped to the
 * owning user.
 */
package com.documind.repository;

import com.documind.entity.Conversation;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface ConversationRepository extends JpaRepository<Conversation, Long> {
    // Finds a conversation only when it belongs to the authenticated user.
    Optional<Conversation> findByIdAndUser_Id(Long id, Long userId);

    // Lists the user's conversations newest first with stable ID tie-breaking.
    Page<Conversation> findAllByUser_IdOrderByUpdatedAtDescIdDesc(Long userId, Pageable pageable);
}

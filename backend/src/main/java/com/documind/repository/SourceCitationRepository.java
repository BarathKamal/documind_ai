/*
 * Provides citation persistence and ordered citation lookup for chat messages.
 */
package com.documind.repository;

import com.documind.entity.SourceCitation;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface SourceCitationRepository extends JpaRepository<SourceCitation, Long> {
    // Returns citations for a message ordered by their persistent identifier.
    List<SourceCitation> findAllByMessage_IdOrderByIdAsc(Long messageId);
}

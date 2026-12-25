package com.documind.repository;

import com.documind.entity.Document;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface DocumentRepository extends JpaRepository<Document, Long> {

    Optional<Document> findByIdAndUser_Id(Long id, Long userId);

    Page<Document> findAllByUser_IdOrderByCreatedAtDescIdDesc(Long userId, Pageable pageable);

    @Query("""
            select document.id from Document document
            where document.user.id = :userId
              and document.status = com.documind.enums.DocumentStatus.READY
              and document.deletionPending = false
            order by document.id
            """)
    List<Long> findReadyDocumentIdsByUserId(@Param("userId") Long userId);
}

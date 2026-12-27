package com.documind.service;

import com.documind.client.DocumentVectorGateway;
import com.documind.dto.response.DocumentResponse;
import com.documind.dto.response.PageResponse;
import com.documind.entity.Document;
import com.documind.entity.User;
import com.documind.enums.DocumentStatus;
import com.documind.exception.DocumentLifecycleException;
import com.documind.exception.RagServiceException;
import com.documind.repository.DocumentRepository;
import com.documind.repository.UserRepository;
import com.documind.util.FileValidator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.core.task.TaskExecutor;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import static com.documind.exception.DocumentLifecycleException.Kind.*;

@Service
public class DocumentService {

    private static final Logger LOGGER = LoggerFactory.getLogger(DocumentService.class);
    private static final int RECOVERY_PAGE_SIZE = 100;

    private final DocumentRepository documents;
    private final UserRepository users;
    private final FileValidator validator;
    private final FileStorageService storage;
    private final ObjectProvider<DocumentVectorGateway> gateway;
    private final TaskExecutor executor;
    private final TransactionTemplate transactions;
    private final Set<Long> scheduled = ConcurrentHashMap.newKeySet();

    public DocumentService(DocumentRepository documents, UserRepository users, FileValidator validator,
                           FileStorageService storage, ObjectProvider<DocumentVectorGateway> gateway,
                           @Qualifier("documentIngestionExecutor") TaskExecutor executor,
                           PlatformTransactionManager transactionManager) {
        this.documents = documents;
        this.users = users;
        this.validator = validator;
        this.storage = storage;
        this.gateway = gateway;
        this.executor = executor;
        this.transactions = new TransactionTemplate(transactionManager);
    }

    public DocumentResponse upload(long userId, MultipartFile file) {
        FileValidator.ValidatedFile validated = validator.validate(file);
        String storageKey = storage.store(file);
        DocumentResponse response;
        try {
            response = transactions.execute(status -> {
                User user = users.findById(userId).orElseThrow(() -> new DocumentLifecycleException(NOT_FOUND));
                Document document = documents.saveAndFlush(new Document(user, validated.filename(),
                        validated.mimeType(), validated.sizeBytes(), storageKey));
                return DocumentResponse.from(document);
            });
        } catch (RuntimeException exception) {
            try {
                storage.delete(storageKey);
            } catch (RuntimeException cleanupFailure) {
                LOGGER.error("Could not clean up a failed document upload; exceptionType={}",
                        cleanupFailure.getClass().getSimpleName());
            }
            throw exception;
        }

        // This executes only after the metadata transaction has committed.
        scheduleIngestion(response.id());
        return response;
    }

    @Transactional(readOnly = true)
    public PageResponse<DocumentResponse> list(long userId, int page, int size) {
        return PageResponse.from(documents.findAllByUser_IdOrderByCreatedAtDescIdDesc(
                userId, PageRequest.of(page, size)).map(DocumentResponse::from));
    }

    public void delete(long userId, long documentId) {
        String storageKey = transactions.execute(status -> {
            Document document = documents.findLockedByIdAndUserId(documentId, userId)
                    .orElseThrow(() -> new DocumentLifecycleException(NOT_FOUND));
            if (document.getStatus() == DocumentStatus.PROCESSING) {
                throw new DocumentLifecycleException(PROCESSING_CONFLICT);
            }
            document.markDeletionPending();
            return document.getStorageKey();
        });

        // The pending marker is durable before either external deletion operation.
        try {
            requireGateway().delete(userId, documentId);
        } catch (RagServiceException exception) {
            throw downstreamFailure(exception);
        }
        storage.delete(storageKey);
        transactions.executeWithoutResult(status ->
                documents.findLockedByIdAndUserId(documentId, userId).ifPresent(documents::delete));
    }

    @EventListener(ApplicationReadyEvent.class)
    public void recoverProcessingDocuments() {
        long afterId = 0;
        while (true) {
            List<Long> ids = documents.findProcessingIdsAfter(afterId, PageRequest.of(0, RECOVERY_PAGE_SIZE));
            if (ids.isEmpty()) {
                return;
            }
            for (Long id : ids) {
                scheduleIngestion(id);
            }
            afterId = ids.get(ids.size() - 1);
        }
    }

    private void scheduleIngestion(long documentId) {
        if (!scheduled.add(documentId)) {
            return;
        }
        try {
            executor.execute(() -> {
                try {
                    ingest(documentId);
                } finally {
                    scheduled.remove(documentId);
                }
            });
        } catch (TaskRejectedException exception) {
            scheduled.remove(documentId);
            markFailed(documentId, "Document processing queue is full.");
        }
    }

    private void ingest(long documentId) {
        IngestionTarget target = transactions.execute(status -> documents.findById(documentId)
                .filter(document -> document.getStatus() == DocumentStatus.PROCESSING && !document.isDeletionPending())
                .map(document -> new IngestionTarget(document.getUser().getId(), document.getFilename(),
                        document.getStorageKey()))
                .orElse(null));
        if (target == null) {
            return;
        }
        try {
            int count = requireGateway().ingest(target.userId(), documentId, target.filename(),
                    storage.load(target.storageKey()));
            if (count <= 0) {
                markFailed(documentId, "No extractable document content was indexed.");
                return;
            }
            transactions.executeWithoutResult(status -> documents.findLockedByIdAndUserId(documentId, target.userId())
                    .filter(document -> document.getStatus() == DocumentStatus.PROCESSING)
                    .ifPresent(document -> document.markReady(count)));
        } catch (RuntimeException exception) {
            LOGGER.warn("Document ingestion failed: documentId={}, exceptionType={}",
                    documentId, exception.getClass().getSimpleName());
            String reason = exception instanceof DocumentLifecycleException lifecycle
                    && lifecycle.getKind() == RAG_UNAVAILABLE
                    ? "The document indexing service is unavailable." : "Document indexing failed.";
            markFailed(documentId, reason);
        }
    }

    private void markFailed(long documentId, String reason) {
        transactions.executeWithoutResult(status -> documents.findById(documentId)
                .filter(document -> document.getStatus() == DocumentStatus.PROCESSING)
                .ifPresent(document -> document.markFailed(reason)));
    }

    private DocumentVectorGateway requireGateway() {
        DocumentVectorGateway available = gateway.getIfAvailable();
        if (available == null) {
            throw new DocumentLifecycleException(RAG_UNAVAILABLE);
        }
        return available;
    }

    private DocumentLifecycleException downstreamFailure(RagServiceException exception) {
        return switch (exception.getFailure()) {
            case TIMEOUT -> new DocumentLifecycleException(RAG_TIMEOUT);
            case REJECTED, INVALID_RESPONSE -> new DocumentLifecycleException(RAG_REJECTED);
            case UNAVAILABLE -> new DocumentLifecycleException(RAG_UNAVAILABLE);
        };
    }

    private record IngestionTarget(long userId, String filename, String storageKey) {}
}

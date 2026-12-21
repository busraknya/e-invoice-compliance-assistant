package com.einvoice.assistant.document;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.ai.vectorstore.filter.FilterExpressionBuilder;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

/**
 * Upload flow. Rule: cheap and reversible work first, the expensive network call (embedding) last.
 * No @Transactional around the whole flow on purpose: it would hold a database connection
 * open during the embedding call (up to timeout x attempts). We undo by hand instead (compensation).
 */
@Service
public class DocumentService {

    private static final Logger log = LoggerFactory.getLogger(DocumentService.class);

    private final UploadValidator validator;
    private final DocumentChunker chunker;
    private final DocumentRepository repository;
    private final VectorStore vectorStore;
    private final IngestionProperties ingestion;

    public DocumentService(UploadValidator validator, DocumentChunker chunker,
                           DocumentRepository repository, VectorStore vectorStore,
                           IngestionProperties ingestion) {
        this.validator = validator;
        this.chunker = chunker;
        this.repository = repository;
        this.vectorStore = vectorStore;
        this.ingestion = ingestion;
    }

    public DocumentResponse ingest(String originalFilename, byte[] content, String language) {
        // 1. Checks (no I/O).
        String filename = validator.cleanFilename(originalFilename);
        DocumentType type = validator.detectType(filename, content);
        String lang = validator.validateLanguage(language);
        String sha256 = validator.sha256(content);

        // 2. Fast duplicate check: saves the parsing work for the common case.
        repository.findIdBySha256(sha256).ifPresent(existingId -> {
            throw new DuplicateDocumentException(existingId);
        });

        // 3. Read + split (local, free).
        UUID id = UUID.randomUUID();
        List<Document> chunks = chunker.split(type, content, Map.of(
                "document_id", id.toString(),
                "filename", filename,
                "language", lang));

        // 4. Claim the hash. If two equal uploads race, the UNIQUE constraint lets only one win,
        //    and the loser stops here, before paying for embeddings.
        try {
            repository.insert(id, filename, type, lang, sha256, content.length, chunks.size());
        } catch (DuplicateKeyException e) {
            throw new DuplicateDocumentException(repository.findIdBySha256(sha256).orElse(null));
        }

        // 5. Embed + store chunks (network). On failure, undo step 4 and any chunks already stored.
        //    Sent in batches with a pause between them, to stay under the free Gemini quota.
        try {
            int batchSize = ingestion.batchSize();
            for (int from = 0; from < chunks.size(); from += batchSize) {
                int to = Math.min(from + batchSize, chunks.size());
                vectorStore.add(chunks.subList(from, to));

                boolean lastBatch = (to == chunks.size());
                if (!lastBatch) {
                    pauseBetweenBatches();
                }
            }
        } catch (RuntimeException e) {
            compensate(id, e);
            throw e;
        }
        return new DocumentResponse(id, filename, lang, chunks.size());
    }

    private void pauseBetweenBatches() {
        try {
            Thread.sleep(ingestion.pause());
        } catch (InterruptedException e) {
            // Someone asked this thread to stop (for example, the app is shutting down).
            // Keep that signal for the code above us, and stop the upload: the caller undoes it.
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Upload was interrupted", e);
        }
    }

    private void compensate(UUID id, RuntimeException cause) {
        try {
            // Filter built with the builder (not a string), and the value is our own UUID.
            vectorStore.delete(new FilterExpressionBuilder().eq("document_id", id.toString()).build());
            repository.deleteById(id);
        } catch (RuntimeException cleanupError) {
            // Keep the original error for the client; record the cleanup problem for us.
            cause.addSuppressed(cleanupError);
            log.error("Cleanup after failed upload did not finish, document id {}", id, cleanupError);
        }
    }
}

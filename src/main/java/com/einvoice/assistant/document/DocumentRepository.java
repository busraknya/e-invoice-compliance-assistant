package com.einvoice.assistant.document;

import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * The "document" table (one row per uploaded file). Chunks live in "vector_store".
 * Plain SQL with named parameters: values are always bound, never glued into the SQL text,
 * so there is no SQL injection.
 */
@Repository
public class DocumentRepository {

    private final JdbcClient jdbc;

    public DocumentRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Throws DuplicateKeyException when the sha256 already exists (UNIQUE constraint). */
    public void insert(UUID id, String filename, DocumentType type, String language,
                       String sha256, long sizeBytes, int chunkCount) {
        jdbc.sql("""
                INSERT INTO document (id, filename, content_type, language, sha256, size_bytes, chunk_count)
                VALUES (:id, :filename, :contentType, :language, :sha256, :sizeBytes, :chunkCount)
                """)
                .param("id", id)
                .param("filename", filename)
                .param("contentType", type.mediaType())
                .param("language", language)
                .param("sha256", sha256)
                .param("sizeBytes", sizeBytes)
                .param("chunkCount", chunkCount)
                .update();
    }

    public Optional<UUID> findIdBySha256(String sha256) {
        return jdbc.sql("SELECT id FROM document WHERE sha256 = :sha256")
                .param("sha256", sha256)
                .query(UUID.class)
                .optional();
    }

    public void deleteById(UUID id) {
        jdbc.sql("DELETE FROM document WHERE id = :id")
                .param("id", id)
                .update();
    }
}

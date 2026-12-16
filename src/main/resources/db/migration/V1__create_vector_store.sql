-- Table for document chunks and their embeddings.
-- Column names and types match what Spring AI PgVectorStore expects.
CREATE EXTENSION IF NOT EXISTS vector;

CREATE TABLE vector_store (
    id        uuid PRIMARY KEY,
    content   text NOT NULL,
    metadata  json,
    embedding vector(768) NOT NULL  -- must match app.ai.embedding-dimensions
);

-- HNSW index for fast similarity search with cosine distance.
-- Default build settings (m = 16, ef_construction = 64); tune only after measuring (stage 7).
CREATE INDEX vector_store_embedding_hnsw_idx
    ON vector_store USING hnsw (embedding vector_cosine_ops);

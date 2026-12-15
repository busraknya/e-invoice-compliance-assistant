-- One row per uploaded file. Chunks in vector_store point here with metadata "document_id".
CREATE TABLE document (
    id           uuid PRIMARY KEY,
    filename     text        NOT NULL,
    content_type text        NOT NULL,
    language     varchar(2)  NOT NULL CHECK (language IN ('tr', 'en')),
    sha256       char(64)    NOT NULL UNIQUE,  -- same file twice -> rejected by the database
    size_bytes   bigint      NOT NULL CHECK (size_bytes > 0),
    chunk_count  integer     NOT NULL CHECK (chunk_count >= 0),
    created_at   timestamptz NOT NULL DEFAULT now()
);

package com.einvoice.assistant.document;

import java.util.List;
import java.util.Map;
import org.springframework.ai.document.Document;
import org.springframework.ai.reader.markdown.MarkdownDocumentReader;
import org.springframework.ai.reader.markdown.config.MarkdownDocumentReaderConfig;
import org.springframework.ai.reader.pdf.PagePdfDocumentReader;
import org.springframework.ai.transformer.splitter.TokenTextSplitter;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.stereotype.Component;

/**
 * Turns an uploaded file into chunks that are ready for embedding.
 * Local work only: no model call, no database.
 */
@Component
public class DocumentChunker {

    static final int CHUNK_SIZE_TOKENS = 800;
    static final int CHUNK_OVERLAP_TOKENS = 100;

    /**
     * Upper limit per document (about 125 PDF pages). Measured: a 9.6 MB text PDF gave 5998 chunks,
     * about 5 s of parsing and 150-250 MB of heap, and would need thousands of embedding calls.
     * Check this value again against the real guideline documents (stage 3).
     */
    static final int MAX_CHUNKS = 500;

    /** Built once: creating the tokenizer is not free. */
    private final TokenTextSplitter splitter = TokenTextSplitter.builder()
            .withChunkSize(CHUNK_SIZE_TOKENS)
            .withChunkOverlap(CHUNK_OVERLAP_TOKENS)
            .build();

    private final int maxChunks;

    public DocumentChunker() {
        this(MAX_CHUNKS);
    }

    /** For tests: a small limit, so the test does not need a huge document. */
    DocumentChunker(int maxChunks) {
        this.maxChunks = maxChunks;
    }

    /**
     * 1. Read: PDF page by page (adds "page_number"), Markdown by headings.
     * 2. Split into chunks of at most CHUNK_SIZE_TOKENS, CHUNK_OVERLAP_TOKENS shared with the neighbour.
     * 3. Put every entry of {@code metadata} into every chunk.
     * 4. Unreadable file, no text at all (for example a scanned PDF) or more than the chunk limit:
     *    InvalidDocumentException.
     */
    public List<Document> split(DocumentType type, byte[] content, Map<String, Object> metadata) {
        ByteArrayResource resource = new ByteArrayResource(content); // in memory, nothing on disk

        List<Document> pages;
        try {
            pages = switch (type) {
                case PDF -> new PagePdfDocumentReader(resource).get();
                case MARKDOWN -> new MarkdownDocumentReader(resource, MarkdownDocumentReaderConfig.defaultConfig()).get();
            };
        } catch (RuntimeException e) {
            // Fixed message: parser details (e.getMessage()) must not reach the client.
            throw new InvalidDocumentException("The file could not be read.");
        }

        List<Document> chunks = splitter.apply(pages);
        if (chunks.isEmpty()) {
            throw new InvalidDocumentException("The file has no readable text.");
        }
        // Checked here, before the database and before any (paid) embedding call.
        if (chunks.size() > maxChunks) {
            throw new InvalidDocumentException(
                    "The document is too large to index (max " + maxChunks + " chunks). Split it into smaller files.");
        }

        for (Document chunk : chunks) {
            chunk.getMetadata().putAll(metadata);
        }
        return chunks;
    }
}

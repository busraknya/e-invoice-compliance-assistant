package com.einvoice.assistant.document;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.knuddels.jtokkit.Encodings;
import com.knuddels.jtokkit.api.Encoding;
import com.knuddels.jtokkit.api.EncodingType;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.junit.jupiter.api.Test;
import org.springframework.ai.document.Document;

class DocumentChunkerTest {

    private static final Map<String, Object> METADATA =
            Map.of("document_id", "11111111-1111-1111-1111-111111111111", "filename", "guide", "language", "en");

    private final DocumentChunker chunker = new DocumentChunker();

    // --- Markdown ---

    @Test
    void shortMarkdown_givesChunks_withOurMetadata() {
        byte[] md = "# VAT\nThe standard VAT rate is 20 percent.\n".getBytes(StandardCharsets.UTF_8);

        List<Document> chunks = chunker.split(DocumentType.MARKDOWN, md, METADATA);

        assertFalse(chunks.isEmpty());
        for (Document chunk : chunks) {
            assertTrue(chunk.getMetadata().entrySet().containsAll(METADATA.entrySet()),
                    "every chunk must carry our metadata");
        }
    }

    @Test
    void longMarkdown_isSplit_intoChunksOfAtMost800Tokens() {
        StringBuilder text = new StringBuilder("# Rules\n");
        for (int i = 1; i <= 400; i++) {
            text.append("Rule ").append(i).append(": an e-invoice must have a valid tax number. ");
        }

        List<Document> chunks = chunker.split(DocumentType.MARKDOWN,
                text.toString().getBytes(StandardCharsets.UTF_8), METADATA);

        assertTrue(chunks.size() > 1, "a long text must give more than one chunk");
        Encoding tokenizer = Encodings.newDefaultEncodingRegistry().getEncoding(EncodingType.CL100K_BASE);
        for (Document chunk : chunks) {
            int tokens = tokenizer.countTokens(chunk.getText());
            assertTrue(tokens <= DocumentChunker.CHUNK_SIZE_TOKENS, "chunk has " + tokens + " tokens");
        }
    }

    @Test
    void documentOverTheChunkLimit_isRejected_beforeAnyEmbedding() {
        StringBuilder text = new StringBuilder("# Rules\n");
        for (int i = 1; i <= 400; i++) {
            text.append("Rule ").append(i).append(": an e-invoice must have a valid tax number. ");
        }
        DocumentChunker smallLimit = new DocumentChunker(2); // this text gives more than 2 chunks

        assertThrows(InvalidDocumentException.class, () -> smallLimit.split(DocumentType.MARKDOWN,
                text.toString().getBytes(StandardCharsets.UTF_8), METADATA));
    }

    // --- PDF ---

    @Test
    void pdf_givesChunks_withPageNumber_andOurMetadata() throws IOException {
        byte[] pdf = pdfWithPages("Page one: invoice rules.", "Page two: VAT rules.");

        List<Document> chunks = chunker.split(DocumentType.PDF, pdf, METADATA);

        assertFalse(chunks.isEmpty());
        for (Document chunk : chunks) {
            assertTrue(chunk.getMetadata().containsKey("page_number"), "PDF chunks must say their page");
            assertEquals("en", chunk.getMetadata().get("language"));
        }
    }

    @Test
    void pdfWithoutText_isRejected() throws IOException {
        // Like a scanned PDF: pages exist, but there is no text layer.
        byte[] pdf = pdfWithPages("", "");

        assertThrows(InvalidDocumentException.class, () -> chunker.split(DocumentType.PDF, pdf, METADATA));
    }

    @Test
    void brokenPdf_isRejected_notA500() {
        // Passes the magic bytes check, but is not a real PDF.
        byte[] broken = "%PDF-1.7 this is not really a pdf".getBytes(StandardCharsets.US_ASCII);

        assertThrows(InvalidDocumentException.class, () -> chunker.split(DocumentType.PDF, broken, METADATA));
    }

    /** Builds a small real PDF in memory; an empty string gives a page with no text. */
    private static byte[] pdfWithPages(String... pageTexts) throws IOException {
        try (PDDocument doc = new PDDocument(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            for (String pageText : pageTexts) {
                PDPage page = new PDPage();
                doc.addPage(page);
                if (!pageText.isEmpty()) {
                    try (PDPageContentStream stream = new PDPageContentStream(doc, page)) {
                        stream.beginText();
                        stream.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
                        stream.newLineAtOffset(50, 700);
                        stream.showText(pageText);
                        stream.endText();
                    }
                }
            }
            doc.save(out);
            return out.toByteArray();
        }
    }
}

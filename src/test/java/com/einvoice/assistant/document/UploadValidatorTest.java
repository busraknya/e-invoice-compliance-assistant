package com.einvoice.assistant.document;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

class UploadValidatorTest {

    private final UploadValidator validator = new UploadValidator();

    private static byte[] bytes(String text) {
        return text.getBytes(StandardCharsets.UTF_8);
    }

    // --- detectType ---

    @Test
    void realPdf_isPdf() {
        assertEquals(DocumentType.PDF, validator.detectType("guide.pdf", bytes("%PDF-1.7 ...")));
    }

    @Test
    void pdfName_withoutPdfContent_isRejected() {
        // A renamed file: the name says PDF, the content does not.
        assertThrows(InvalidDocumentException.class,
                () -> validator.detectType("guide.pdf", bytes("MZ this is an exe")));
    }

    @Test
    void markdownFile_isMarkdown() {
        assertEquals(DocumentType.MARKDOWN, validator.detectType("notes.md", bytes("# KDV\nOran %20.")));
    }

    @Test
    void markdownName_withBinaryContent_isRejected() {
        byte[] binary = {'#', ' ', 'h', 'i', 0x00, 0x01};
        assertThrows(InvalidDocumentException.class, () -> validator.detectType("notes.md", binary));
    }

    @Test
    void markdownName_withInvalidUtf8_isRejected() {
        byte[] invalidUtf8 = {'#', ' ', (byte) 0xC3, (byte) 0x28};
        assertThrows(InvalidDocumentException.class, () -> validator.detectType("notes.md", invalidUtf8));
    }

    @Test
    void otherExtension_isRejected() {
        assertThrows(InvalidDocumentException.class, () -> validator.detectType("run.exe", bytes("%PDF-1.7")));
    }

    @Test
    void emptyContent_isRejected() {
        assertThrows(InvalidDocumentException.class, () -> validator.detectType("guide.pdf", new byte[0]));
    }

    @Test
    void extensionCheck_ignoresCase() {
        assertEquals(DocumentType.PDF, validator.detectType("GUIDE.PDF", bytes("%PDF-1.4")));
    }

    // --- validateLanguage ---

    @Test
    void trAndEn_areAccepted() {
        assertEquals("tr", validator.validateLanguage("tr"));
        assertEquals("en", validator.validateLanguage("en"));
    }

    @Test
    void otherLanguages_areRejected() {
        assertThrows(InvalidDocumentException.class, () -> validator.validateLanguage("de"));
        assertThrows(InvalidDocumentException.class, () -> validator.validateLanguage(null));
        assertThrows(InvalidDocumentException.class, () -> validator.validateLanguage(""));
    }

    // --- sha256 ---

    @Test
    void sha256_matchesKnownValue() {
        // Known test value for "abc" (FIPS 180-2).
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
                validator.sha256(bytes("abc")));
    }

    // --- cleanFilename ---

    @Test
    void windowsPath_keepsOnlyName() {
        assertEquals("guide.pdf", validator.cleanFilename("C:\\fakepath\\guide.pdf"));
    }

    @Test
    void pathTraversal_keepsOnlyName() {
        assertEquals("x.md", validator.cleanFilename("../../x.md"));
    }

    @Test
    void controlCharactersInName_areRejected() {
        // A new line in a name could fake a log line later (log injection).
        assertThrows(InvalidDocumentException.class, () -> validator.cleanFilename("a.pdf\nINFO admin login"));
        assertThrows(InvalidDocumentException.class, () -> validator.cleanFilename("x\u0000.md"));
    }

    @Test
    void blankOrTooLongName_isRejected() {
        assertThrows(InvalidDocumentException.class, () -> validator.cleanFilename(null));
        assertThrows(InvalidDocumentException.class, () -> validator.cleanFilename("   "));
        assertThrows(InvalidDocumentException.class, () -> validator.cleanFilename("a".repeat(252) + ".pdf"));
    }
}

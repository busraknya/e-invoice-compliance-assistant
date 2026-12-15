package com.einvoice.assistant.document;

import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Locale;
import org.springframework.stereotype.Component;

/**
 * Upload rules. The file is already in memory and below the size limit
 * (spring.servlet.multipart.max-file-size), so here we check what is inside it.
 * When a rule is broken, throw InvalidDocumentException with a short fixed message.
 */
@Component
public class UploadValidator {

    private static final byte[] PDF_MAGIC = "%PDF-".getBytes(StandardCharsets.US_ASCII);
    private static final int MAX_FILENAME_LENGTH = 255;

    /**
     * Decide the file type from the file name AND the content (never trust the name alone).
     * - Empty content: reject.
     * - PDF: name ends with ".pdf" and content starts with the bytes "%PDF-".
     * - MARKDOWN: name ends with ".md", content is valid UTF-8 and has no zero byte (0x00).
     * - Anything else: reject.
     */
    public DocumentType detectType(String filename, byte[] content) {
        if (content == null || content.length == 0) {
            throw new InvalidDocumentException("The file is empty.");
        }
        // Locale.ROOT: with a Turkish locale, "PDF".toLowerCase() is fine, but "I" becomes "ı".
        String name = filename == null ? "" : filename.toLowerCase(Locale.ROOT);

        if (name.endsWith(".pdf")) {
            if (!startsWith(content, PDF_MAGIC)) {
                throw new InvalidDocumentException("The file content is not a PDF.");
            }
            return DocumentType.PDF;
        }
        if (name.endsWith(".md")) {
            if (containsZeroByte(content) || !isValidUtf8(content)) {
                throw new InvalidDocumentException("The file content is not a UTF-8 text file.");
            }
            return DocumentType.MARKDOWN;
        }
        throw new InvalidDocumentException("Only PDF and Markdown (.md) files are allowed.");
    }

    /** Only "tr" or "en" are allowed. Null or anything else: reject. */
    public String validateLanguage(String language) {
        // Constant first: "tr".equals(null) is false, language.equals("tr") would throw NPE.
        if ("tr".equals(language) || "en".equals(language)) {
            return language;
        }
        throw new InvalidDocumentException("language must be 'tr' or 'en'.");
    }

    /** SHA-256 of the content as 64 lowercase hex characters. */
    public String sha256(byte[] content) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(content);
            return HexFormat.of().formatHex(hash); // lowercase by default
        } catch (NoSuchAlgorithmException e) {
            // Every Java runtime must support SHA-256, so this means a broken JVM, not bad input.
            throw new IllegalStateException("SHA-256 is not available", e);
        }
    }

    /**
     * Keep only the last part of the name: "C:\fakepath\guide.pdf" -> "guide.pdf",
     * "../../x.md" -> "x.md". Reject null or blank results, names longer than 255 characters
     * and names with control characters.
     * We never use this name as a file path; we only store it as text.
     */
    public String cleanFilename(String originalFilename) {
        if (originalFilename == null) {
            throw new InvalidDocumentException("The file name is missing.");
        }
        String normalized = originalFilename.replace('\\', '/');
        String name = normalized.substring(normalized.lastIndexOf('/') + 1).strip();
        if (name.isEmpty()) {
            throw new InvalidDocumentException("The file name is missing.");
        }
        if (name.length() > MAX_FILENAME_LENGTH) {
            throw new InvalidDocumentException("The file name is too long (max 255 characters).");
        }
        // Control characters (new line, zero byte ...) have no place in a name and could fake log lines.
        if (name.chars().anyMatch(Character::isISOControl)) {
            throw new InvalidDocumentException("The file name contains invalid characters.");
        }
        return name;
    }

    private static boolean startsWith(byte[] content, byte[] prefix) {
        if (content.length < prefix.length) {
            return false;
        }
        for (int i = 0; i < prefix.length; i++) {
            if (content[i] != prefix[i]) {
                return false;
            }
        }
        return true;
    }

    private static boolean containsZeroByte(byte[] content) {
        for (byte b : content) {
            if (b == 0) {
                return true;
            }
        }
        return false;
    }

    /** Strict check: new String(bytes, UTF_8) would silently replace bad bytes with '\uFFFD'. */
    private static boolean isValidUtf8(byte[] content) {
        try {
            StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(content));
            return true;
        } catch (CharacterCodingException e) {
            return false;
        }
    }
}

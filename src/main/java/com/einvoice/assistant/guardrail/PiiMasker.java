package com.einvoice.assistant.guardrail;

import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Replaces personal data in a text with numbered placeholders, for example [VKN_1].
 * Runs before the text goes to the embedding model, the chat model or a log.
 * Format check only, no checksum: a mistyped national ID is still personal data.
 * The original values are not kept, so the masking cannot be undone.
 */
@Component
public class PiiMasker {

    private static final Pattern EMAIL = Pattern.compile("[\\w.+-]+@[\\w-]+(?:\\.[\\w-]+)+");
    /** Turkish IBAN: TR + 24 digits, written together or in groups of four. */
    private static final Pattern IBAN =
            Pattern.compile("TR\\d{2}(?: ?\\d{4}){5} ?\\d{2}(?!\\d)", Pattern.CASE_INSENSITIVE);
    /**
     * "123 456 78 90" could also be a list of tax codes, so a number written in groups counts only
     * after one of these words, at most 10 other characters before it ("VKN: ", "VKN numarası ").
     */
    private static final String AFTER_CONTEXT_WORD =
            "(?<=\\b(?:VKN|TCKN|verg[iİ] ?(?:no|numara)|kimlik)[^\\d\\n]{0,10})";

    /** National ID of a person: 11 digits. */
    private static final Pattern TCKN = idNumber(11);
    /** Tax number of a company: 10 digits. A 10-digit phone number also matches; it is personal data too. */
    private static final Pattern VKN = idNumber(10);

    /** Either all digits together (anywhere), or in groups with spaces or "-" (only after a context word). */
    private static Pattern idNumber(int digits) {
        // (?<!\d) and (?!\d): no digit before or after, so we never cut a longer number (e.g. an invoice number).
        String together = "(?<!\\d)\\d{" + digits + "}(?!\\d)";
        String inGroups = AFTER_CONTEXT_WORD + "\\d(?:[ -]?\\d){" + (digits - 1) + "}(?!\\d)";
        return Pattern.compile(together + "|" + inGroups, Pattern.CASE_INSENSITIVE);
    }

    public String mask(String text) {
        // E-mail first: an address can start with a tax number (1234567890@example.com).
        String masked = replaceNumbered(EMAIL, "EMAIL", text);
        masked = replaceNumbered(IBAN, "IBAN", masked);
        masked = replaceNumbered(TCKN, "TCKN", masked);
        masked = replaceNumbered(VKN, "VKN", masked);
        return masked;
    }

    /** The first value becomes [LABEL_1], the next different one [LABEL_2]; the same value keeps its number. */
    private static String replaceNumbered(Pattern pattern, String label, String text) {
        // Local on purpose: this bean is shared by all requests, a field would mix their values.
        Map<String, Integer> seen = new HashMap<>();
        return pattern.matcher(text).replaceAll(match -> {
            String value = match.group().replace(" ", ""); // "123 456 78 90" and "1234567890" are the same
            if (!seen.containsKey(value)) {
                seen.put(value, seen.size() + 1);
            }
            return "[" + label + "_" + seen.get(value) + "]";
        });
    }
}

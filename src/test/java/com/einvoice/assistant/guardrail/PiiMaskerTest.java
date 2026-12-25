package com.einvoice.assistant.guardrail;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/** All values are synthetic examples, not real people or companies. */
class PiiMaskerTest {

    private final PiiMasker masker = new PiiMasker();

    // Step 1: e-mail

    @Test
    void email_isMasked() {
        assertEquals("Mail: [EMAIL_1] dogru mu?", masker.mask("Mail: ali.veli@example.com.tr dogru mu?"));
    }

    // Step 2: IBAN

    @ParameterizedTest
    @ValueSource(strings = {
            "TR330006100519786457841326",
            "TR33 0006 1005 1978 6457 8413 26",
            "tr330006100519786457841326"})
    void iban_isMasked_withOrWithoutSpaces_andInLowerCase(String iban) {
        assertEquals("IBAN [IBAN_1] gecerli mi?", masker.mask("IBAN " + iban + " gecerli mi?"));
    }

    // Step 3: TCKN (11 digits)

    @Test
    void tckn_isMasked() {
        assertEquals("TCKN [TCKN_1] olan alici", masker.mask("TCKN 10000000146 olan alici"));
    }

    @Test
    void tcknWithWrongChecksum_isStillMasked() {
        assertEquals("TCKN [TCKN_1] olan alici", masker.mask("TCKN 10000000147 olan alici"));
    }

    // Step 4: VKN (10 digits)

    @Test
    void vkn_isMasked_alsoWhenItTouchesALetter() {
        assertEquals("VKN [VKN_1] nedir?", masker.mask("VKN 1234567890 nedir?"));
        assertEquals("VKN[VKN_1] nedir?", masker.mask("VKN1234567890 nedir?"));
    }

    @Test
    void emailThatStartsWithAVkn_isMaskedAsOneEmail() {
        // Wrong order would give "[VKN_1]@example.com" and leak the domain.
        assertEquals("Mail [EMAIL_1]", masker.mask("Mail 1234567890@example.com"));
    }

    // Step 5: numbering

    @Test
    void differentValues_getDifferentNumbers_andTheSameValueKeepsItsNumber() {
        assertEquals("Satici [VKN_1], alici [VKN_2], imza [VKN_1]",
                masker.mask("Satici 1234567890, alici 9205121120, imza 1234567890"));
    }

    @Test
    void eachTypeHasItsOwnCounter() {
        assertEquals("[VKN_1] ve [TCKN_1]", masker.mask("1234567890 ve 10000000146"));
    }

    @Test
    void numberingStartsAgainForEachText() {
        masker.mask("1234567890");
        assertEquals("[VKN_1]", masker.mask("9205121120"));
    }

    // Numbers written in groups: only after a context word (VKN, TCKN, vergi no, kimlik)

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "VKN 123 456 78 90 dogru mu?            | VKN [VKN_1] dogru mu?",
            "vkn: 123-456-78-90                     | vkn: [VKN_1]",
            "Vergi numarası 123 456 78 90           | Vergi numarası [VKN_1]",
            "VERGİ NO 123 456 78 90                 | VERGİ NO [VKN_1]",
            "TCKN 100 000 001 46 olan alici         | TCKN [TCKN_1] olan alici",
            "T.C. kimlik no: 100 000 001 46         | T.C. kimlik no: [TCKN_1]",
            "VKN 100 000 001 46                     | VKN [TCKN_1]"})   // wrong label, still masked
    void groupedNumber_afterAContextWord_isMasked(String text, String expected) {
        assertEquals(expected, masker.mask(text));
    }

    @Test
    void sameNumberWithAndWithoutSpaces_keepsItsNumber() {
        assertEquals("VKN [VKN_1], yani [VKN_1]", masker.mask("VKN 123 456 78 90, yani 1234567890"));
    }

    // Must not change: useful numbers in e-invoice questions

    @ParameterizedTest
    @ValueSource(strings = {
            "Fatura no GIB2009000000011 dogru mu?",
            "KDV istisna kodu 301 nedir?",
            "Kodlar 301 302 2026 mi?",
            "Vergi kodlari 301 302 2026 mi?",
            "Fatura tarihi 2026-12-25, tutar 1.250,00 TL",
            "ETTN f47ac10b-58cc-4372-a567-0e02b2c3d479"})
    void otherNumbers_areNotChanged(String text) {
        assertEquals(text, masker.mask(text));
    }
}

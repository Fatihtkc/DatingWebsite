package com.datingapp.backend.security;

import org.junit.jupiter.api.Test;

import java.util.Locale;

import static org.assertj.core.api.Assertions.assertThat;

/** Phase 6b: one normalised form, independent of the JVM's default locale. */
class EmailNormalizerTest {

    @Test
    void trimsAndLowerCases(){
        assertThat(EmailNormalizer.normalize("  Member@Example.TEST ")).isEqualTo("member@example.test");
        assertThat(EmailNormalizer.normalize("")).isEmpty();
        assertThat(EmailNormalizer.normalize(null)).isNull();
    }

    @Test
    void aTurkishDefaultLocaleDoesNotTurnIIntoDotlessI(){
        Locale previous = Locale.getDefault();
        try{
            Locale.setDefault(Locale.forLanguageTag("tr-TR"));
            // The bug this guards against: "I".toLowerCase() is "ı" under tr-TR.
            assertThat("ISTANBUL".toLowerCase()).isEqualTo("ıstanbul");

            assertThat(EmailNormalizer.normalize("ISTANBUL@EXAMPLE.TEST")).isEqualTo("istanbul@example.test");
        } finally {
            Locale.setDefault(previous);
        }
    }
}

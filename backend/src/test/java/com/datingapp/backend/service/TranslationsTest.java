package com.datingapp.backend.service;

import com.datingapp.backend.enums.PhotoRejectionReason;
import com.datingapp.backend.enums.VerificationRejectionReason;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.context.i18n.LocaleContextHolder;

import java.util.Arrays;
import java.util.Locale;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

class TranslationsTest {

    @AfterEach
    void reset(){
        LocaleContextHolder.resetLocaleContext();
    }

    @ParameterizedTest
    @ValueSource(strings = {"tr", "de", "es", "fr"})
    void everyReasonAMemberIsToldIsTranslated(String language){
        Stream.concat(Arrays.stream(PhotoRejectionReason.values()).map(PhotoRejectionReason::getText),
                Arrays.stream(VerificationRejectionReason.values()).map(VerificationRejectionReason::getText))
            .forEach(text -> assertThat(Translations.notification(language, text)).as(text).isNotEqualTo(text));
    }

    @Test
    void notificationsPutTogetherFromPartsAreTranslatedAndMessagesAreNot(){
        assertThat(Translations.notification("tr", "You matched with Ada Lovelace!")).isEqualTo("Ada Lovelace ile eşleştiniz!");
        assertThat(Translations.notification("de", "Your face wasn't clearly visible. You can try again."))
            .isEqualTo("Dein Gesicht war nicht klar zu erkennen. Du kannst es noch einmal versuchen.");
        assertThat(Translations.notification("fr", "See you at eight?")).isEqualTo("See you at eight?");
        assertThat(Translations.notification("en", "Someone likes you!")).isEqualTo("Someone likes you!");
    }

    @Test
    void aLanguageWeDoNotHaveBecomesEnglish(){
        LocaleContextHolder.setLocale(Locale.forLanguageTag("fr-CA"));
        assertThat(Translations.requested()).isEqualTo("fr");
        LocaleContextHolder.setLocale(Locale.JAPANESE);
        assertThat(Translations.requested()).isEqualTo("en");
    }
}

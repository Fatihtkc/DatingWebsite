package com.datingapp.backend.service;

import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

import org.springframework.context.i18n.LocaleContextHolder;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * The texts the server sends outside the web page: e-mails and push messages. The English text is the key
 * (resources/i18n/*.json), as in the web application, which translates everything it shows by itself: answers of the API and
 * stored notifications stay English.
 */
public final class Translations {

    public static final String ENGLISH = "en";
    private static final String TRY_AGAIN = "You can try again.";
    private static final String MATCHED = "You matched with ";

    private static final Map<String, Map<String, String>> DICTIONARIES =
        Stream.of("tr", "de", "es", "fr").collect(Collectors.toUnmodifiableMap(Function.identity(), Translations::read));

    private Translations(){
    }

    /** The language the browser of this request asks for, or English. */
    public static String requested(){
        String language = LocaleContextHolder.getLocale().getLanguage();
        return DICTIONARIES.containsKey(language) ? language : ENGLISH;
    }

    /** The text in that language; a text or language we do not have stays as it is. */
    public static String translate(String language, String text){
        return DICTIONARIES.getOrDefault(language, Map.of()).getOrDefault(text, text);
    }

    /** Title or body of a notification: also the two that are put together from parts. What a member wrote stays as it is. */
    public static String notification(String language, String text){
        if (text.startsWith(MATCHED) && text.endsWith("!")){
            return translate(language, MATCHED + "{name}!").replace("{name}", text.substring(MATCHED.length(), text.length() - 1));
        }
        if (text.endsWith(" " + TRY_AGAIN)){
            return translate(language, text.substring(0, text.length() - TRY_AGAIN.length() - 1)) + " " + translate(language, TRY_AGAIN);
        }
        return translate(language, text);
    }

    private static Map<String, String> read(String language){
        try (InputStream file = Translations.class.getResourceAsStream("/i18n/" + language + ".json")){
            return JsonMapper.shared().readValue(file, new TypeReference<Map<String, String>>(){});
        } catch (IOException e){
            throw new UncheckedIOException(e);
        }
    }
}

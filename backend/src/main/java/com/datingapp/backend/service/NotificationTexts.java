package com.datingapp.backend.service;

/**
 * Notification title and body fit their columns (VARCHAR(255), V1). A message notification quotes the message,
 * which may be up to 2000 characters: it is cut on a code point boundary (never inside an emoji) with an ellipsis.
 */
public final class NotificationTexts {

    public static final int MAX_LENGTH = 255;

    private NotificationTexts(){
    }

    public static String clip(String text){
        if (text == null || text.codePointCount(0, text.length()) <= MAX_LENGTH){
            return text;
        }
        return text.substring(0, text.offsetByCodePoints(0, MAX_LENGTH - 1)) + "\u2026";
    }
}

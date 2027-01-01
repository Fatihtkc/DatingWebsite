package com.datingapp.backend.media;

import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The one definition of a stored upload (Phase 7). FileStorageService writes files named
 * {@code <lower-case UUID>.jpg|png} into the upload folder and records them as {@code /uploads/<name>}.
 * Anything else is not ours: it is never served, never deleted from disk and never shown (root issue S6).
 */
public final class MediaUrls {

    public static final String PREFIX = "/uploads/";

    public static final Pattern FILE_NAME =
        Pattern.compile("^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\\.(jpg|png)$");

    /** {@code /uploads/<name>} with a stored name. */
    private static final Pattern RELATIVE =
        Pattern.compile("^/uploads/([0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\\.(?:jpg|png))$");

    /** {@code http(s)://<host[:port]>/uploads/<name>}: how staff photo URLs were stored before Phase 7. */
    private static final Pattern ABSOLUTE =
        Pattern.compile("^https?://[A-Za-z0-9.\\-]+(?::\\d{1,5})?/uploads/([0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\\.(?:jpg|png))$");

    private MediaUrls(){}

    public static boolean isStoredFileName(String name){
        return name != null && FILE_NAME.matcher(name).matches();
    }

    /** Whether this is the relative URL of a stored upload. */
    public static boolean isStoredUpload(String url){
        return url != null && RELATIVE.matcher(url).matches();
    }

    /** The URL of a stored file name. */
    public static String forFileName(String name){
        return PREFIX + name;
    }

    /**
     * The relative form of a URL that names a stored upload, given either relative or as the old absolute form;
     * empty for anything else (left alone by callers, never guessed at).
     */
    public static Optional<String> toRelative(String url){
        if(url == null){
            return Optional.empty();
        }
        Matcher relative = RELATIVE.matcher(url);
        if(relative.matches()){
            return Optional.of(url);
        }
        Matcher absolute = ABSOLUTE.matcher(url);
        if(absolute.matches()){
            return Optional.of(PREFIX + absolute.group(1));
        }
        return Optional.empty();
    }
}

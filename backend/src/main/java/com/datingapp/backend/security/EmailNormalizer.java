package com.datingapp.backend.security;

import java.util.Locale;

/**
 * The one way an e-mail address is normalised (Phase 6b): surrounding spaces removed, lower case with
 * {@link Locale#ROOT}. ROOT matters: under a Turkish default locale {@code "I".toLowerCase()} is a dotless
 * "ı", so the same address would produce two keys.
 *
 * Applied wherever an address enters or is compared: signup, check-user, login and its lockout key, OTP send
 * and verify, forgot-password, staff hiring and updates, the account e-mail registry and the EMAIL rate-limit
 * key. Stored addresses are normalised (V5), so tokens carry the normalised form.
 */
public final class EmailNormalizer {

    private EmailNormalizer(){}

    /** Null stays null; blank becomes empty. */
    public static String normalize(String email){
        return email == null ? null : email.trim().toLowerCase(Locale.ROOT);
    }
}

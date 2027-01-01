package com.datingapp.backend.seed;

import java.security.SecureRandom;

/**
 * Passwords for the seed's own accounts: 24 characters from SecureRandom, always with an upper-case letter, a
 * lower-case letter and a digit (the account password rules). Never written to the source, a migration or a tracked
 * file: the runner writes them only to the local credentials file it was given (gitignored).
 */
final class SeedPasswords {

    private static final String UPPER = "ABCDEFGHJKLMNPQRSTUVWXYZ";
    private static final String LOWER = "abcdefghijkmnopqrstuvwxyz";
    private static final String DIGITS = "23456789";
    private static final String ALL = UPPER + LOWER + DIGITS;
    private static final SecureRandom RANDOM = new SecureRandom();

    private SeedPasswords(){
    }

    static String generate(){
        char[] chars = new char[24];
        chars[0] = UPPER.charAt(RANDOM.nextInt(UPPER.length()));
        chars[1] = LOWER.charAt(RANDOM.nextInt(LOWER.length()));
        chars[2] = DIGITS.charAt(RANDOM.nextInt(DIGITS.length()));
        for (int i = 3; i < chars.length; i++){
            chars[i] = ALL.charAt(RANDOM.nextInt(ALL.length()));
        }
        for (int i = chars.length - 1; i > 0; i--){
            int j = RANDOM.nextInt(i + 1);
            char swap = chars[i];
            chars[i] = chars[j];
            chars[j] = swap;
        }
        return new String(chars);
    }
}

package com.datingapp.backend.security;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;

/** Random values handed to a browser, and the SHA-256 under which the server stores them. */
public final class Tokens {

    private static final SecureRandom RANDOM = new SecureRandom();

    private Tokens(){}

    /** 256 random bits, safe in URLs and cookies. */
    public static String random(){
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    public static String sha256(String value){
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e){
            throw new IllegalStateException(e);
        }
    }
}

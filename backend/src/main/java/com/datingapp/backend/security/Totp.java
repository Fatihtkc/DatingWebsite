package com.datingapp.backend.security;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.net.URLEncoder;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.time.Instant;

/**
 * Time-based one-time passwords (RFC 6238) as authenticator apps expect them: HMAC-SHA1, 30 seconds, six digits.
 * A code is also accepted one step early or late, for clocks that are a little off.
 */
public final class Totp {

    static final int STEP_SECONDS = 30;
    private static final String BASE32 = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";
    private static final SecureRandom RANDOM = new SecureRandom();

    private Totp(){}

    /** A new 160-bit key in Base32, the form people can type into an app. */
    public static String newSecret(){
        return randomBase32(32);
    }

    public static String randomBase32(int length){
        StringBuilder text = new StringBuilder(length);
        for (int i = 0; i < length; i++){
            text.append(BASE32.charAt(RANDOM.nextInt(BASE32.length())));
        }
        return text.toString();
    }

    /** The time step this code belongs to, or -1 when it is wrong or its step is not after {@code lastStep}. */
    public static long matchingStep(String secret, String code, long lastStep, Instant now){
        long current = now.getEpochSecond() / STEP_SECONDS;
        for (long step = current - 1; step <= current + 1; step++){
            if (step > lastStep && code(secret, step).equals(code)){
                return step;
            }
        }
        return -1;
    }

    public static String code(String secret, long step){
        try {
            Mac mac = Mac.getInstance("HmacSHA1");
            mac.init(new SecretKeySpec(decodeBase32(secret), "HmacSHA1"));
            byte[] hash = mac.doFinal(ByteBuffer.allocate(Long.BYTES).putLong(step).array());
            int offset = hash[hash.length - 1] & 0x0f;
            int value = ByteBuffer.wrap(hash, offset, Integer.BYTES).getInt() & 0x7fffffff;
            return String.format("%06d", value % 1_000_000);
        } catch (GeneralSecurityException e){
            throw new IllegalStateException(e);
        }
    }

    /** What the QR code holds. */
    public static String uri(String secret, String account){
        return "otpauth://totp/SoulM:" + URLEncoder.encode(account, StandardCharsets.UTF_8).replace("+", "%20") + "?secret=" + secret + "&issuer=SoulM";
    }

    static byte[] decodeBase32(String text){
        ByteBuffer bytes = ByteBuffer.allocate(text.length() * 5 / 8);
        int buffer = 0;
        int bits = 0;
        for (char c : text.toCharArray()){
            buffer = buffer << 5 | BASE32.indexOf(c);
            bits += 5;
            if (bits >= 8){
                bits -= 8;
                bytes.put((byte) (buffer >> bits));
                buffer &= (1 << bits) - 1;
            }
        }
        return bytes.array();
    }
}

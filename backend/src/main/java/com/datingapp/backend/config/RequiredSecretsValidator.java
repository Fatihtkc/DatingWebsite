package com.datingapp.backend.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Locale;

/**
 * Stops the application at startup when a secret is missing, too weak or still a template placeholder.
 *
 * Secrets come only from environment variables (see application.properties). An unset variable already
 * fails placeholder resolution; this check covers values that are set but unusable. Messages name the
 * property only and never include its value.
 */
@Component
public class RequiredSecretsValidator {

    /** HS512 needs a key of at least 512 bits (JwtUtil decodes jwt.secret as Base64). */
    static final int MIN_JWT_SECRET_BYTES = 64;
    static final int MIN_OTP_SECRET_LENGTH = 32;
    private static final String PLACEHOLDER_MARKER = "change_me";

    public RequiredSecretsValidator(
            @Value("${jwt.secret}") String jwtSecret,
            @Value("${app.security.otp-secret}") String otpSecret,
            @Value("${spring.datasource.password}") String dbPassword,
            @Value("${spring.mail.username}") String mailUsername,
            @Value("${spring.mail.password}") String mailPassword){

        List<String> problems = validate(jwtSecret, otpSecret, dbPassword, mailUsername, mailPassword);
        if (!problems.isEmpty()){
            throw new IllegalStateException("Invalid secret configuration: " + String.join("; ", problems)
                + ". Secrets are read from environment variables, see docs/security/secret-rotation.md.");
        }
    }

    static List<String> validate(String jwtSecret, String otpSecret, String dbPassword, String mailUsername, String mailPassword){
        List<String> problems = new ArrayList<>();

        if (isBlank(jwtSecret)){
            problems.add("jwt.secret (JWT_SECRET) is empty");
        } else {
            try {
                if (Base64.getDecoder().decode(jwtSecret.trim()).length < MIN_JWT_SECRET_BYTES){
                    problems.add("jwt.secret (JWT_SECRET) must decode to at least " + MIN_JWT_SECRET_BYTES + " bytes");
                }
            } catch (IllegalArgumentException e){
                problems.add("jwt.secret (JWT_SECRET) is not valid Base64");
            }
        }

        if (isBlank(otpSecret)){
            problems.add("app.security.otp-secret (OTP_SECRET) is empty");
        } else if (otpSecret.length() < MIN_OTP_SECRET_LENGTH){
            problems.add("app.security.otp-secret (OTP_SECRET) must be at least " + MIN_OTP_SECRET_LENGTH + " characters");
        }

        checkNotPlaceholder("jwt.secret (JWT_SECRET)", jwtSecret, problems);
        checkNotPlaceholder("app.security.otp-secret (OTP_SECRET)", otpSecret, problems);
        checkNotPlaceholder("spring.datasource.password (DB_PASSWORD)", dbPassword, problems);
        checkNotPlaceholder("spring.mail.username (MAIL_USERNAME)", mailUsername, problems);
        checkNotPlaceholder("spring.mail.password (MAIL_PASSWORD)", mailPassword, problems);

        return problems;
    }

    private static void checkNotPlaceholder(String name, String value, List<String> problems){
        if (value != null && value.toLowerCase(Locale.ROOT).contains(PLACEHOLDER_MARKER)){
            problems.add(name + " still contains a template placeholder");
        }
    }

    private static boolean isBlank(String value){
        return value == null || value.isBlank();
    }
}

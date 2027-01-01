package com.datingapp.backend.config;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RequiredSecretsValidatorTest {

    private static final String VALID_JWT = base64Of(64);
    private static final String VALID_OTP = "o".repeat(32);

    @Test
    void acceptsStrongSecrets(){
        assertThat(RequiredSecretsValidator.validate(VALID_JWT, VALID_OTP, "db-pass", "mail@example.test", "mail-pass")).isEmpty();
    }

    @Test
    void rejectsJwtSecretShorterThan64Bytes(){
        assertThat(RequiredSecretsValidator.validate(base64Of(63), VALID_OTP, "db", "mail", "pass"))
            .singleElement().asString().contains("JWT_SECRET").contains("64 bytes");
    }

    @Test
    void rejectsJwtSecretThatIsNotBase64(){
        assertThat(RequiredSecretsValidator.validate("not base64 at all!", VALID_OTP, "db", "mail", "pass"))
            .singleElement().asString().contains("not valid Base64");
    }

    @Test
    void rejectsShortOrEmptyOtpSecret(){
        assertThat(RequiredSecretsValidator.validate(VALID_JWT, "short", "db", "mail", "pass"))
            .singleElement().asString().contains("OTP_SECRET");
        assertThat(RequiredSecretsValidator.validate(VALID_JWT, " ", "db", "mail", "pass"))
            .singleElement().asString().contains("OTP_SECRET").contains("empty");
    }

    @Test
    void rejectsTemplatePlaceholdersInAnySecret(){
        List<String> problems = RequiredSecretsValidator.validate(VALID_JWT, VALID_OTP, "CHANGE_ME", "change_me", "Change_Me_Too");
        assertThat(problems).hasSize(3)
            .anySatisfy(p -> assertThat(p).contains("DB_PASSWORD"))
            .anySatisfy(p -> assertThat(p).contains("MAIL_USERNAME"))
            .anySatisfy(p -> assertThat(p).contains("MAIL_PASSWORD"));
    }

    @Test
    void constructorFailsWithoutRevealingTheValue(){
        String secretLookingValue = "super-sensitive-value";
        assertThatThrownBy(() -> new RequiredSecretsValidator(VALID_JWT, secretLookingValue, "db", "mail", "pass"))
            .isInstanceOf(IllegalStateException.class)
            .hasMessageContaining("OTP_SECRET")
            .hasMessageNotContaining(secretLookingValue);
    }

    private static String base64Of(int bytes){
        return Base64.getEncoder().encodeToString("k".repeat(bytes).getBytes(StandardCharsets.US_ASCII));
    }
}

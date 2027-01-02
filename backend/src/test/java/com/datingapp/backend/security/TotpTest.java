package com.datingapp.backend.security;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

class TotpTest {

    /** The key of the RFC 6238 test vectors ("12345678901234567890") in Base32. */
    private static final String RFC_KEY = "GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ";

    @Test
    void matchesTheTestVectorsOfTheStandard(){
        assertThat(Totp.decodeBase32(RFC_KEY)).isEqualTo("12345678901234567890".getBytes(StandardCharsets.US_ASCII));
        assertThat(Totp.code(RFC_KEY, 59 / 30)).isEqualTo("287082");
        assertThat(Totp.code(RFC_KEY, 1111111109L / 30)).isEqualTo("081804");
        assertThat(Totp.code(RFC_KEY, 1234567890L / 30)).isEqualTo("005924");
        assertThat(Totp.code(RFC_KEY, 20000000000L / 30)).isEqualTo("353130");
    }

    @Test
    void acceptsOneStepEarlyOrLateAndNoStepTwice(){
        Instant now = Instant.ofEpochSecond(1_800_000_000);
        long step = 60_000_000;
        for (long near = step - 1; near <= step + 1; near++){
            assertThat(Totp.matchingStep(RFC_KEY, Totp.code(RFC_KEY, near), 0, now)).isEqualTo(near);
            assertThat(Totp.matchingStep(RFC_KEY, Totp.code(RFC_KEY, near), near, now)).isEqualTo(-1);
        }
        assertThat(Totp.matchingStep(RFC_KEY, Totp.code(RFC_KEY, step - 2), 0, now)).isEqualTo(-1);
        assertThat(Totp.matchingStep(RFC_KEY, "", 0, now)).isEqualTo(-1);
    }

    @Test
    void aSealedKeyOpensOnlyForItsAccountAndWithTheSameServerSecret() throws GeneralSecurityException {
        SecretBox box = new SecretBox("first-server-secret-of-this-test");
        String sealed = box.seal(RFC_KEY, "USER:1");

        assertThat(sealed).doesNotContain(RFC_KEY).isNotEqualTo(box.seal(RFC_KEY, "USER:1"));
        assertThat(box.open(sealed, "USER:1")).contains(RFC_KEY);
        assertThat(box.open(sealed, "MODERATOR:1")).isEmpty();
        assertThat(new SecretBox("second-server-secret-of-this-test").open(sealed, "USER:1")).isEmpty();
    }

    @Test
    void oneIpv6NetworkIsOneClient(){
        assertThat(ClientAddress.key("203.0.113.7")).isEqualTo("203.0.113.7");
        assertThat(ClientAddress.key("2001:db8:1:2::1")).isEqualTo(ClientAddress.key("2001:db8:1:2:ffff::9"));
        assertThat(ClientAddress.key("2001:db8:1:3::1")).isNotEqualTo(ClientAddress.key("2001:db8:1:2::1"));
        assertThat(ClientAddress.key("::ffff:203.0.113.7")).isEqualTo("203.0.113.7");
    }
}

package com.datingapp.backend.config;

import com.datingapp.backend.dto.user.UserUpdateDTO;

import com.fasterxml.jackson.core.json.PackageVersion;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.exc.InvalidFormatException;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Audit 2026-12-22: with Jackson 2.21.4 a JSON string bound to a Double ("height") was checked in quadratic time
 * (GHSA-p6pp-m3f8-5c89): 40,000 characters cost 6 s of CPU per request, on endpoints without a body size limit. The
 * pom pins the patched 2.21.7; this fails if an older one comes back.
 */
class JacksonNumberParsingTest {

    @Test
    void aLongNonNumericStringForADoubleIsRefusedQuickly() {
        String body = "{\"height\":\"" + "1".repeat(40_000) + "x\"}";
        ObjectMapper mapper = new ObjectMapper();

        long started = System.nanoTime();
        assertThatThrownBy(() -> mapper.readValue(body, UserUpdateDTO.class)).isInstanceOf(InvalidFormatException.class);
        long millis = (System.nanoTime() - started) / 1_000_000;

        assertThat(millis).as("was about 6000 ms with jackson-core 2.21.4").isLessThan(1_000);
    }

    @Test
    void thePatchedJacksonIsOnTheClasspath() {
        assertThat(PackageVersion.VERSION.getMinorVersion()).isEqualTo(21);
        assertThat(PackageVersion.VERSION.getPatchLevel()).isGreaterThanOrEqualTo(7);
    }
}

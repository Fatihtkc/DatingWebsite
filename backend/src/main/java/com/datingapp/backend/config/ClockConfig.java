package com.datingapp.backend.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

/**
 * The application's notion of "now" (Phase 6a): ages and the 18+ rule are computed from it, so tests can fix
 * the date. Server-local zone, like every other LocalDate/LocalDateTime in the API.
 */
@Configuration
public class ClockConfig {

    @Bean
    public Clock clock(){
        return Clock.systemDefaultZone();
    }
}

package com.datingapp.backend.monitoring;

import org.springframework.boot.security.autoconfigure.actuate.web.servlet.EndpointRequest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;

/**
 * Health and metrics. They are served on their own port ({@code management.server.port}), which listens on the
 * loopback address by default and, in the deployment, only inside the container network: the reverse proxy never
 * forwards to it. That port, not a login, is the access control, so Prometheus and the container health check
 * need no credentials. Only {@code health} and {@code prometheus} are exposed.
 */
@Configuration
public class MonitoringConfig {

    /** Before the application's chain: no HTTPS redirect, rate limit or token check on the management port. */
    @Bean
    @Order(0)
    SecurityFilterChain managementSecurity(HttpSecurity http) throws Exception {
        return http
            .securityMatcher(EndpointRequest.toAnyEndpoint())
            .csrf(csrf -> csrf.disable())
            .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .authorizeHttpRequests(auth -> auth.anyRequest().permitAll())
            .build();
    }
}

package com.datingapp.backend.config;

import java.util.List;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter;
import org.springframework.security.web.header.writers.StaticHeadersWriter;

import com.datingapp.backend.security.CustomAccessDeniedHandler;
import com.datingapp.backend.security.CustomAuthenticationEntryPoint;
import com.datingapp.backend.security.JwtAuthenticationFilter;
import com.datingapp.backend.security.ratelimit.RateLimitFilter;

import lombok.RequiredArgsConstructor;

import org.springframework.security.config.annotation.web.builders.HttpSecurity;

@Configuration
@EnableMethodSecurity
@RequiredArgsConstructor
public class SecurityConfig {

    private final JwtAuthenticationFilter jwtAuthenticationFilter;
    private final RateLimitFilter rateLimitFilter;
    private final CustomAccessDeniedHandler accessDeniedHandler;
    private final CustomAuthenticationEntryPoint authenticationEntryPoint;

    @Value("${app.cors.allowed-origins}")
    private String allowedOrigin;

    @Value("${app.require-ssl:false}")
    private boolean requireSsl;

    @Bean
    public PasswordEncoder passwordEncoder(){
        return new BCryptPasswordEncoder();
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {

        if (requireSsl){
            // Spring Security 6.5 replacement of requiresChannel(...requiresSecure()): plain-HTTP requests are redirected to
            // HTTPS. Behind the proxy, "secure" comes from X-Forwarded-Proto sent by a trusted proxy (Phase 10).
            http.redirectToHttps(org.springframework.security.config.Customizer.withDefaults());
        }

        return http
            .csrf(csrf -> csrf.disable())

            .cors(cors -> cors.configurationSource(request -> {
                CorsConfiguration config = new CorsConfiguration();

                config.setAllowedOrigins(List.of(allowedOrigin));
                config.setAllowedMethods(List.of("GET", "POST", "PUT", "DELETE", "OPTIONS"));
                config.setAllowedHeaders(List.of("Authorization", "Content-Type"));
                config.setAllowCredentials(true); // the refresh cookie (SessionCookies); only with one exact origin

                return config;
            }))

            .sessionManagement(session -> session.sessionCreationPolicy( SessionCreationPolicy.STATELESS))

            // Phase 10: on top of Spring Security's defaults (nosniff, no-store for API responses, X-XSS-Protection 0):
            // HSTS for a year with subdomains (sent on HTTPS requests only), no framing, no referrer, and no camera,
            // microphone or geolocation for anything this server serves.
            .headers(headers -> headers
                .httpStrictTransportSecurity(hsts -> hsts.includeSubDomains(true).maxAgeInSeconds(31_536_000))
                .frameOptions(frame -> frame.deny())
                .referrerPolicy(referrer -> referrer.policy(ReferrerPolicyHeaderWriter.ReferrerPolicy.NO_REFERRER))
                .addHeaderWriter(new StaticHeadersWriter("Permissions-Policy", "camera=(), microphone=(), geolocation=()")))

            .exceptionHandling(exception -> exception.authenticationEntryPoint(authenticationEntryPoint).accessDeniedHandler(accessDeniedHandler))

            .authorizeHttpRequests(auth -> auth
                .requestMatchers(
                    "/api/users/signup",
                    "/api/users/check-user"
                ).permitAll()
                .requestMatchers("/api/auth/**").permitAll()
                .requestMatchers("/chat/**").permitAll()
                // Phase 7: MediaController decides per file (approved photos are public; the rest needs the right
                // account and otherwise answers 404). Only GET: nothing else exists under /uploads.
                .requestMatchers(org.springframework.http.HttpMethod.GET, "/uploads/*").permitAll()
                .anyRequest().authenticated()
            )

            .addFilterBefore(jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class)
            .addFilterAfter(rateLimitFilter, JwtAuthenticationFilter.class)
            .build();
    }

    @Bean
    public AuthenticationManager authenticationManager(AuthenticationConfiguration configuration) throws Exception{
        return configuration.getAuthenticationManager();
    }
}
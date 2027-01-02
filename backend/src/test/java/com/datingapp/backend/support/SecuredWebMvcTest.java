package com.datingapp.backend.support;

import com.datingapp.backend.security.SessionCookies;
import com.datingapp.backend.config.RateLimitConfig;
import com.datingapp.backend.config.SecurityConfig;
import com.datingapp.backend.security.CustomAccessDeniedHandler;
import com.datingapp.backend.security.CustomAuthenticationEntryPoint;
import com.datingapp.backend.security.AccessTokenAuthenticator;
import com.datingapp.backend.security.JwtUtil;
import com.datingapp.backend.service.impl.CustomUserDetailsServiceImpl;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Companion to {@code @WebMvcTest(SomeController.class)}: loads the real security setup (filter chain,
 * method security, rate-limit rules, JSON 401/403 handlers) with the "test" profile, and mocks the
 * beans the JWT filter needs (the token checks themselves are covered by AccessTokenAuthenticatorTest).
 * No database, Firebase, AWS or Docker is involved.
 *
 * Authenticate requests with {@link WithMockAccount}; the controller's own services still need
 * {@code @MockitoBean} fields in the test class.
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.TYPE)
@ActiveProfiles("test")
@Import({SecurityConfig.class, RateLimitConfig.class, CustomAccessDeniedHandler.class, CustomAuthenticationEntryPoint.class, SessionCookies.class})
@MockitoBean(types = {JwtUtil.class, CustomUserDetailsServiceImpl.class, AccessTokenAuthenticator.class})
public @interface SecuredWebMvcTest {
}

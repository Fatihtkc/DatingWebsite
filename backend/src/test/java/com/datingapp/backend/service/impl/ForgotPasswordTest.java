package com.datingapp.backend.service.impl;

import com.datingapp.backend.model.Token;
import com.datingapp.backend.repository.EmailVerificationRepository;
import com.datingapp.backend.security.ratelimit.OtpSendRateLimiter;
import com.datingapp.backend.service.EmailService;
import com.datingapp.backend.service.OtpService;
import com.datingapp.backend.service.TokenService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Duration;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Phase 10 (found by SecurityMatrixIT): a reset link is mailed only to a member's address. Before, any typed
 * address got a mail (with a token that was never stored), and a mail failure answered 500.
 */
@ExtendWith(MockitoExtension.class)
class ForgotPasswordTest {

    @Mock private OtpService otpService;
    @Mock private EmailService emailService;
    @Mock private TokenService tokenService;
    @Mock private OtpSendRateLimiter otpSendRateLimiter;
    @Mock private EmailVerificationRepository emailVerificationRepository;

    private VerificationServiceImpl service;

    @BeforeEach
    void setUp(){
        service = new VerificationServiceImpl(otpService, emailService, tokenService, otpSendRateLimiter, emailVerificationRepository,
            new com.datingapp.backend.security.ratelimit.InMemoryRateLimitStore());
    }

    @Test
    void anUnknownAddressGetsNoMail(){
        when(tokenService.createPasswordResetToken(eq("nobody@example.test"), anyString(), any(Duration.class))).thenReturn(false);

        service.forgotPassword("  Nobody@Example.TEST ");

        verify(emailService, never()).sendTokenEmail(anyString(), anyString(), any(), anyString());
    }

    @Test
    void aMemberGetsTheLinkForTheStoredToken(){
        when(tokenService.createPasswordResetToken(eq("member@example.test"), anyString(), any(Duration.class))).thenReturn(true);

        service.forgotPassword("member@example.test");

        verify(emailService).sendTokenEmail(eq("member@example.test"), anyString(), eq(Token.TokenType.PASSWORD_RESET), anyString());
    }
}

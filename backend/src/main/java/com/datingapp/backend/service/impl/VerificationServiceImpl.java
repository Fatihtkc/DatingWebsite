package com.datingapp.backend.service.impl;

import com.datingapp.backend.service.Translations;
import com.datingapp.backend.security.EmailNormalizer;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.datingapp.backend.exception.InvalidOtpException;
import com.datingapp.backend.exception.InvalidTokenTypeException;
import com.datingapp.backend.exception.TooManyRequestsException;
import com.datingapp.backend.model.EmailVerification;
import com.datingapp.backend.model.Token;
import com.datingapp.backend.repository.EmailVerificationRepository;
import com.datingapp.backend.security.ratelimit.OtpSendRateLimiter;
import com.datingapp.backend.service.EmailService;
import com.datingapp.backend.service.OtpService;
import com.datingapp.backend.service.TokenService;
import com.datingapp.backend.service.VerificationService;

import io.github.bucket4j.Bandwidth;
import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class VerificationServiceImpl implements VerificationService {

    private final OtpService otpService;
    private final EmailService emailService;
    private final TokenService tokenService;
    private final OtpSendRateLimiter otpSendRateLimiter;
    private final EmailVerificationRepository emailVerificationRepository;


    private final com.datingapp.backend.security.ratelimit.RateLimitStore rateLimitStore;

    /** Reset links: 3 per 15 minutes per address, counted in the shared store (S7). */
    static final io.github.bucket4j.BucketConfiguration RESET_REQUESTS = io.github.bucket4j.BucketConfiguration.builder()
        .addLimit(Bandwidth.builder().capacity(3).refillGreedy(3, Duration.ofMinutes(15)).build())
        .build();


    @Override
    public void sendVerificationCode(String email){

        String normalizedEmail = EmailNormalizer.normalize(email);

        otpSendRateLimiter.checkAndRecord(normalizedEmail);

        String otp = otpService.generateOtp();

        otpService.storeOtp(normalizedEmail, otp);

        emailService.sendOtpEmail(normalizedEmail, otp, Translations.requested());
    }

    @Override
    @Transactional
    public void verifyOtp(String email, String otp) {

        String normalizedEmail = EmailNormalizer.normalize(email);

        boolean valid = otpService.verifyOtp(normalizedEmail, otp);

        if(!valid){
            throw new InvalidOtpException("Invalid or expired OTP.");
        }

        LocalDateTime now = LocalDateTime.now();

        EmailVerification verification = emailVerificationRepository.findByEmail(normalizedEmail).orElseGet(EmailVerification::new);

        verification.setEmail(normalizedEmail);
        verification.setVerifiedAt(now);
        verification.setExpiresAt(now.plusMinutes(15));

        emailVerificationRepository.save(verification);
    }

    @Override
    public void forgotPassword(String email){

        String normalizedEmail = EmailNormalizer.normalize(email);

        if(!rateLimitStore.tryConsume("password-reset:" + normalizedEmail, RESET_REQUESTS)){
            throw new TooManyRequestsException("Too many password reset requests. Please try again later.");
        }

        String token = UUID.randomUUID().toString();

        // Phase 10 (found by SecurityMatrixIT): a link goes out only when a member with this address exists. It used
        // to be mailed to any address typed in (with a token that was never stored), so the endpoint could send mail
        // to anyone, and a mail failure answered 500. Sending is asynchronous, so the answer (always 200) takes the
        // same time either way and says nothing about the address.
        if(tokenService.createPasswordResetToken(normalizedEmail, token, Duration.ofMinutes(15))){
            emailService.sendTokenEmail(normalizedEmail, token, Token.TokenType.PASSWORD_RESET, Translations.requested());
        }
    }

    @Override
    public void validateToken(String token, String type){

        Token.TokenType tokenType;

        try {
            tokenType = Token.TokenType.valueOf(type);
        } catch (IllegalArgumentException e){
            throw new InvalidTokenTypeException("Invalid token type.");
        }

        tokenService.validateToken(token, tokenType);
    }

    @Override
    public void resetPassword(String token, String newPassword){

        tokenService.resetPassword(token, newPassword);
    }
}
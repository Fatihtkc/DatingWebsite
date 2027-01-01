package com.datingapp.backend.controller;

import com.datingapp.backend.dto.ForgotPasswordRequest;
import com.datingapp.backend.dto.PasswordResetRequest;
import com.datingapp.backend.dto.SendVerificationRequest;
import com.datingapp.backend.dto.TokenValidationRequest;
import com.datingapp.backend.dto.VerifyOtpRequest;
import com.datingapp.backend.service.VerificationService;

import jakarta.validation.Valid;

import lombok.RequiredArgsConstructor;

import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * S9 (2026-11-27): every sensitive value (e-mail, one-time code, reset token) travels in a JSON body. A query
 * string ends up in access logs, proxy logs and browser history; a body does not. Requests in the old query
 * form are refused (400 INVALID_REQUEST: no body).
 */
@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class VerificationController {

    private final VerificationService verificationService;

    @PostMapping("/send-verification")
    @PreAuthorize("permitAll()") // public (Phase 10: every handler states its rule)
    public ResponseEntity<String> sendVerification(@Valid @RequestBody SendVerificationRequest request){

        verificationService.sendVerificationCode(request.getEmail());

        return ResponseEntity.ok("OTP sent to email.");
    }

    @PostMapping("/verify")
    @PreAuthorize("permitAll()") // public (Phase 10: every handler states its rule)
    public ResponseEntity<String> verifyOtp(@Valid @RequestBody VerifyOtpRequest request){

        verificationService.verifyOtp(request.getEmail(), request.getOtp());

        return ResponseEntity.ok("OTP verified successfully.");
    }

    @PostMapping("/forgot-password")
    @PreAuthorize("permitAll()") // public (Phase 10: every handler states its rule)
    public ResponseEntity<String> forgotPassword(@Valid @RequestBody ForgotPasswordRequest request){

        verificationService.forgotPassword(request.getEmail());

        return ResponseEntity.ok("If the account exists, a password reset email has been sent.");
    }

    /** S9: POST with a body (was GET ?token=&type=, which put the token in every access log). */
    @PostMapping("/validate")
    @PreAuthorize("permitAll()") // public (Phase 10: every handler states its rule)
    public ResponseEntity<String> validateToken(@Valid @RequestBody TokenValidationRequest request){

        verificationService.validateToken(request.getToken(), request.getType());

        return ResponseEntity.ok("Token is valid.");
    }

    @PostMapping("/reset-password")
    @PreAuthorize("permitAll()") // public (Phase 10: every handler states its rule)
    public ResponseEntity<String> resetPassword(@Valid @RequestBody PasswordResetRequest request){

        verificationService.resetPassword(request.getToken(), request.getNewPassword());

        return ResponseEntity.ok("Password successfully updated.");
    }
}

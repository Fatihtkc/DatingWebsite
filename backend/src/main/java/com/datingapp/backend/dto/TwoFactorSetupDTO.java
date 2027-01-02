package com.datingapp.backend.dto;

/** The new authenticator key: as text to type, and as the otpauth URI for a QR code. Shown once, before it is confirmed. */
public record TwoFactorSetupDTO(String secret, String uri){}

package com.datingapp.backend.dto;

/** {@code required}: staff cannot turn it off. */
public record TwoFactorStatusDTO(boolean enabled, boolean required, int recoveryCodesLeft){}

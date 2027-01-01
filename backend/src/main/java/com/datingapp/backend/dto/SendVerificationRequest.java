package com.datingapp.backend.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import lombok.Data;
import lombok.NoArgsConstructor;

/** POST /api/auth/send-verification (S9): the address travels in the body, never in the URL (access logs). */
@Data
@NoArgsConstructor
public class SendVerificationRequest {

    @NotBlank
    @Email
    @Size(max = 255)
    private String email;
}

package com.datingapp.backend.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import lombok.Data;
import lombok.NoArgsConstructor;

/** POST /api/auth/verify (S9): the address and the code travel in the body, never in the URL. */
@Data
@NoArgsConstructor
public class VerifyOtpRequest {

    @NotBlank
    @Email
    @Size(max = 255)
    private String email;

    /** Six digits (OtpServiceImpl). */
    @NotBlank
    @Pattern(regexp = "^\\d{6}$")
    private String otp;
}

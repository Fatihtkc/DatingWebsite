package com.datingapp.backend.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import lombok.Data;
import lombok.NoArgsConstructor;

/** POST /api/auth/validate (S9): the reset token travels in the body, never in the URL. */
@Data
@NoArgsConstructor
public class TokenValidationRequest {

    @NotBlank
    @Size(max = 128)
    private String token;

    /** A Token.TokenType name: PASSWORD_RESET. */
    @NotBlank
    private String type;
}

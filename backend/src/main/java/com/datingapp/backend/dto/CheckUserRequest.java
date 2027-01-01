package com.datingapp.backend.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * POST /api/users/check-user (S9, 2026-12-22): the address and the username travel in the body, never in the URL
 * (access logs, proxies, browser history), like the OTP requests. The old GET with a query string answers 400.
 */
@Data
@NoArgsConstructor
public class CheckUserRequest {

    @NotBlank
    @Size(max = 255)
    private String email;

    @NotBlank
    @Size(max = 255)
    private String username;
}

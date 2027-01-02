package com.datingapp.backend.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** A banned member has no session, so the appeal carries the login itself. */
public record BanAppealRequestDTO(
    @NotBlank(message = "Email cannot be blank") @Email(message = "Please enter a valid email") String email,
    @NotBlank(message = "Password cannot be blank") String password,
    @NotBlank(message = "Please write why the ban is a mistake.") @Size(max = 1000, message = "At most 1000 characters.") String message
) {}

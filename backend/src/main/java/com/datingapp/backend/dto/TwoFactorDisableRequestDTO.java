package com.datingapp.backend.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record TwoFactorDisableRequestDTO(@NotBlank @Size(max = 128) String password, @NotBlank @Size(max = 20) String code){}

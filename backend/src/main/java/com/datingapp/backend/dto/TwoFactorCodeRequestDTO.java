package com.datingapp.backend.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record TwoFactorCodeRequestDTO(@NotBlank @Size(max = 20) String code){}

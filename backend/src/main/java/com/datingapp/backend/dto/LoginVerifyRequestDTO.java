package com.datingapp.backend.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record LoginVerifyRequestDTO(@NotBlank @Size(max = 64) String challenge, @NotBlank @Size(max = 20) String code){}

package com.datingapp.backend.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record LoginSetupRequestDTO(@NotBlank @Size(max = 64) String challenge){}

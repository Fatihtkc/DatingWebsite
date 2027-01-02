package com.datingapp.backend.dto;

import com.datingapp.backend.enums.VerificationRejectionReason;

import jakarta.validation.constraints.NotNull;

public record VerificationRejectionDTO(@NotNull(message = "Choose a reason.") VerificationRejectionReason reason){
}

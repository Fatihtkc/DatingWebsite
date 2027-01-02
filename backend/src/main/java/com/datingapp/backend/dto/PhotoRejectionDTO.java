package com.datingapp.backend.dto;

import com.datingapp.backend.enums.PhotoRejectionReason;

import jakarta.validation.constraints.NotNull;

/** PUT /api/moderation/images/{id}/reject. */
public record PhotoRejectionDTO(@NotNull(message = "Choose a reason.") PhotoRejectionReason reason){
}

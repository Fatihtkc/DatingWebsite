package com.datingapp.backend.dto.user;

import com.datingapp.backend.enums.BanReason;

import jakarta.validation.constraints.NotNull;

/** PUT /api/moderation/ban-user/{id}. */
public record BanRequestDTO(@NotNull(message = "Choose a reason.") BanReason reason){
}

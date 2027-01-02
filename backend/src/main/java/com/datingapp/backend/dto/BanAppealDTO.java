package com.datingapp.backend.dto;

import com.datingapp.backend.dto.PhotoReviewDTO.Reviewer;
import com.datingapp.backend.enums.BanReason;

import java.time.LocalDateTime;

/** An open appeal as staff see it, with the ban it is about ({@code bannedBy} and {@code bannedAt} are null for bans from before V17). */
public record BanAppealDTO(Long id, String message, LocalDateTime createdAt, PendingImageDTO.Owner user, BanReason reason, LocalDateTime bannedAt,
                           Reviewer bannedBy) {}

package com.datingapp.backend.dto;

import com.datingapp.backend.enums.ModerationStatus;
import com.datingapp.backend.enums.Role;

import java.time.LocalDateTime;

/**
 * V14: one entry of the photo review history (staff only). {@code imageUrl} is served to staff while the photo
 * exists and is not rejected; after a rejection or a replacement it answers 404 and the screen shows a placeholder.
 */
public record PhotoReviewDTO(
    Long id,
    Long imageId,
    String imageUrl,
    PendingImageDTO.Owner user,
    ModerationStatus previousStatus,
    ModerationStatus decision,
    com.datingapp.backend.enums.PhotoRejectionReason reason,
    Reviewer reviewer,
    LocalDateTime reviewedAt
){
    /** The staff account that decided: its table, its id in that table, and its name when the account still exists. */
    public record Reviewer(Role type, Long id, String name){}
}

package com.datingapp.backend.dto;

import com.datingapp.backend.enums.ModerationStatus;

/**
 * An entry of the moderators' photo queue (Phase 7). Replaces the UserImage entity the endpoint used to return
 * (A4), whose owner was never serialised. {@code imageUrl} is served to staff by MediaController.
 */
public record PendingImageDTO(Long id, String imageUrl, ModerationStatus moderationStatus, Owner user){

    public record Owner(Long id, String username, String firstName){}
}

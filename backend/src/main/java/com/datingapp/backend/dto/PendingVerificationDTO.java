package com.datingapp.backend.dto;

import com.datingapp.backend.enums.VerificationPose;

import java.time.LocalDateTime;
import java.util.List;

/** One selfie waiting for a moderator, with the approved profile photos to compare it with. */
public record PendingVerificationDTO(Long id, VerificationPose pose, String selfieUrl, LocalDateTime submittedAt,
                                     PendingImageDTO.Owner user, List<ImageDTO> photos){
}

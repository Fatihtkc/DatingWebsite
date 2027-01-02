package com.datingapp.backend.dto.user;

import com.datingapp.backend.enums.VerificationPose;
import com.datingapp.backend.enums.VerificationRejectionReason;
import com.datingapp.backend.enums.VerificationStatus;

import java.time.LocalDateTime;

/**
 * Where the member stands with verifying the profile.
 *
 * @param verified        other members see the badge
 * @param status          the latest attempt; null when there was none
 * @param pose            while STARTED: what to do in the selfie
 * @param expiresAt       while STARTED: the selfie must arrive before this
 * @param rejectionReason when REJECTED
 */
public record VerificationDTO(boolean verified, VerificationStatus status, VerificationPose pose, LocalDateTime expiresAt,
                              VerificationRejectionReason rejectionReason){
}

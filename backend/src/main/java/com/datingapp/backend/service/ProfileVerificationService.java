package com.datingapp.backend.service;

import com.datingapp.backend.dto.PendingVerificationDTO;
import com.datingapp.backend.dto.user.VerificationDTO;
import com.datingapp.backend.enums.VerificationRejectionReason;
import com.datingapp.backend.security.CustomUserDetails;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.web.multipart.MultipartFile;

/**
 * Profile verification by people: the server picks a pose, the member sends a selfie in it, and a moderator compares it
 * with the profile photos. Only staff can open the selfie, and it is deleted with the decision.
 */
public interface ProfileVerificationService {

    VerificationDTO current(Long userId);

    /** Picks a pose (a new one each time). 409 ALREADY_VERIFIED, VERIFICATION_PENDING or PHOTO_REQUIRED (no approved photo). */
    VerificationDTO start(Long userId);

    /** 409 VERIFICATION_NOT_STARTED when no pose was asked for, or too long ago. */
    VerificationDTO submit(Long userId, MultipartFile selfie);

    Page<PendingVerificationDTO> queue(Pageable pageable);

    /** Repeating the same decision changes nothing; the opposite one is a 409. */
    void approve(Long verificationId, CustomUserDetails moderator);

    void reject(Long verificationId, VerificationRejectionReason reason, CustomUserDetails moderator);
}

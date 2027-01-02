package com.datingapp.backend.controller;

import com.datingapp.backend.service.BanAppealService;
import com.datingapp.backend.dto.BanAppealDTO;
import com.datingapp.backend.dto.VerificationRejectionDTO;
import com.datingapp.backend.dto.PendingVerificationDTO;
import com.datingapp.backend.service.ProfileVerificationService;
import jakarta.validation.Valid;
import com.datingapp.backend.dto.PhotoRejectionDTO;
import com.datingapp.backend.dto.user.MemberReviewDTO;
import com.datingapp.backend.dto.user.BanRequestDTO;
import com.datingapp.backend.dto.user.UserAdminDTO;
import com.datingapp.backend.dto.PendingImageDTO;
import com.datingapp.backend.dto.PhotoReviewDTO;
import com.datingapp.backend.security.CustomUserDetails;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import com.datingapp.backend.service.ModerationService;
import com.datingapp.backend.service.UserImageService;

import lombok.RequiredArgsConstructor;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/moderation")
@RequiredArgsConstructor
public class ModerationController {

    private final ModerationService moderationService;
    private final UserImageService userImageService;
    private final ProfileVerificationService verificationService;
    private final BanAppealService appealService;

    @GetMapping("/pending-users")
    @PreAuthorize("hasRole('MODERATOR')")
    public ResponseEntity<Page<UserAdminDTO>> getPendingUsers(@PageableDefault(page = 0, size = 20) Pageable pageable){

        return ResponseEntity.ok(moderationService.listPendingUsers(pageable));
    }

    @PutMapping("/approve-user/{userId}")
    @PreAuthorize("hasRole('MODERATOR') or hasRole('MANAGER')")
    public ResponseEntity<UserAdminDTO> approveUser(@PathVariable Long userId, @AuthenticationPrincipal CustomUserDetails principal){

        return ResponseEntity.ok(moderationService.approveUser(userId, principal));
    }

    @PutMapping("/ban-user/{userId}")
    @PreAuthorize("hasRole('MODERATOR') or hasRole('MANAGER')")
    public ResponseEntity<UserAdminDTO> banUser(@PathVariable Long userId, @RequestBody @Valid BanRequestDTO request, @AuthenticationPrincipal CustomUserDetails principal){

        return ResponseEntity.ok(moderationService.banUser(userId, request.reason(), principal));
    }

    @GetMapping("/users/{userId}")
    @PreAuthorize("hasRole('MODERATOR') or hasRole('MANAGER')")
    public ResponseEntity<MemberReviewDTO> getMember(@PathVariable Long userId){

        return ResponseEntity.ok(moderationService.getMember(userId));
    }

    @GetMapping("/pending-images")
    @PreAuthorize("hasRole('MODERATOR') or hasRole('MANAGER')")
    public ResponseEntity<Page<PendingImageDTO>> getPendingImages(@PageableDefault(page = 0, size = 20) Pageable pageable){

        return ResponseEntity.ok(userImageService.getPendingImages(pageable));
    }

    // V14 (2026-12-21): moderators only (managers see the queue and the history). 204; repeating it changes
    // nothing; a rejected photo answers 409. Recorded with the moderator and the time.
    @PutMapping("/images/{imageId}/approve")
    @PreAuthorize("hasRole('MODERATOR')")
    public ResponseEntity<Void> approveImage(@PathVariable Long imageId, @AuthenticationPrincipal CustomUserDetails principal){

        userImageService.approveImage(imageId, principal);

        return ResponseEntity.noContent().build();
    }

    // Phase 7. 204; idempotent. The photo is no longer served, and its file is deleted after commit (outbox).
    // V14: moderators only, recorded with the moderator and the time.
    @PutMapping("/images/{imageId}/reject")
    @PreAuthorize("hasRole('MODERATOR')")
    public ResponseEntity<Void> rejectImage(@PathVariable Long imageId, @RequestBody @Valid PhotoRejectionDTO request, @AuthenticationPrincipal CustomUserDetails principal){

        userImageService.rejectImage(imageId, request.reason(), principal);

        return ResponseEntity.noContent().build();
    }

    /** Selfies waiting to be compared with the profile photos, oldest first. */
    @GetMapping("/verifications")
    @PreAuthorize("hasRole('MODERATOR') or hasRole('MANAGER')")
    public ResponseEntity<Page<PendingVerificationDTO>> getVerifications(@PageableDefault(page = 0, size = 20) Pageable pageable){

        return ResponseEntity.ok(verificationService.queue(pageable));
    }

    @PutMapping("/verifications/{verificationId}/approve")
    @PreAuthorize("hasRole('MODERATOR')")
    public ResponseEntity<Void> approveVerification(@PathVariable Long verificationId, @AuthenticationPrincipal CustomUserDetails principal){

        verificationService.approve(verificationId, principal);

        return ResponseEntity.noContent().build();
    }

    @PutMapping("/verifications/{verificationId}/reject")
    @PreAuthorize("hasRole('MODERATOR')")
    public ResponseEntity<Void> rejectVerification(@PathVariable Long verificationId, @RequestBody @Valid VerificationRejectionDTO request, @AuthenticationPrincipal CustomUserDetails principal){

        verificationService.reject(verificationId, request.reason(), principal);

        return ResponseEntity.noContent().build();
    }

    /** Banned members who ask to have the ban looked at again, oldest first. */
    @GetMapping("/appeals")
    @PreAuthorize("hasRole('MODERATOR') or hasRole('MANAGER')")
    public ResponseEntity<Page<BanAppealDTO>> getAppeals(@PageableDefault(page = 0, size = 20) Pageable pageable){

        return ResponseEntity.ok(appealService.queue(pageable));
    }

    /** Lifts the ban. */
    @PutMapping("/appeals/{appealId}/accept")
    @PreAuthorize("hasRole('MODERATOR') or hasRole('MANAGER')")
    public ResponseEntity<Void> acceptAppeal(@PathVariable Long appealId, @AuthenticationPrincipal CustomUserDetails principal){

        appealService.accept(appealId, principal);

        return ResponseEntity.noContent().build();
    }

    /** Keeps the ban; 409 OWN_DECISION for the moderator who made it. */
    @PutMapping("/appeals/{appealId}/reject")
    @PreAuthorize("hasRole('MODERATOR') or hasRole('MANAGER')")
    public ResponseEntity<Void> rejectAppeal(@PathVariable Long appealId, @AuthenticationPrincipal CustomUserDetails principal){

        appealService.reject(appealId, principal);

        return ResponseEntity.noContent().build();
    }

    // V14: the review history, newest first; optionally one photo's.
    @GetMapping("/image-reviews")
    @PreAuthorize("hasRole('MODERATOR') or hasRole('MANAGER')")
    public ResponseEntity<Page<PhotoReviewDTO>> getPhotoReviews(@RequestParam(required = false) Long imageId,
                                                                @PageableDefault(page = 0, size = 20) Pageable pageable){

        return ResponseEntity.ok(userImageService.getPhotoReviews(imageId, pageable));
    }
}

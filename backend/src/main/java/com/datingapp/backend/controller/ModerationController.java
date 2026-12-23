package com.datingapp.backend.controller;

import com.datingapp.backend.dto.complaint.ComplaintDTO;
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

    @GetMapping("/pending-users")
    @PreAuthorize("hasRole('MODERATOR')")
    public ResponseEntity<Page<UserAdminDTO>> getPendingUsers(@PageableDefault(page = 0, size = 20) Pageable pageable){

        return ResponseEntity.ok(moderationService.listPendingUsers(pageable));
    }

    @PutMapping("/approve-user/{userId}")
    @PreAuthorize("hasRole('MODERATOR')")
    public ResponseEntity<UserAdminDTO> approveUser(@PathVariable Long userId){

        return ResponseEntity.ok(moderationService.approveUser(userId));
    }

    @PutMapping("/ban-user/{userId}")
    @PreAuthorize("hasRole('MODERATOR')")
    public ResponseEntity<UserAdminDTO> banUser(@PathVariable Long userId){

        return ResponseEntity.ok(moderationService.banUser(userId));
    }

    @GetMapping("/complaints")
    @PreAuthorize("hasRole('MODERATOR')")
    public ResponseEntity<Page<ComplaintDTO>> getAllComplaints(@PageableDefault(page = 0, size = 20) Pageable pageable){

        return ResponseEntity.ok(moderationService.listAllComplaints(pageable));
    }

    @GetMapping("/moderation/pending-images")
    @PreAuthorize("hasRole('MODERATOR') or hasRole('MANAGER')")
    public ResponseEntity<Page<PendingImageDTO>> getPendingImages(@PageableDefault(page = 0, size = 20) Pageable pageable){

        return ResponseEntity.ok(userImageService.getPendingImages(pageable));
    }

    // V14 (2026-12-21): moderators only (managers see the queue and the history). 204; repeating it changes
    // nothing; a rejected photo answers 409. Recorded with the moderator and the time.
    @PutMapping("/moderation/images/{imageId}/approve")
    @PreAuthorize("hasRole('MODERATOR')")
    public ResponseEntity<Void> approveImage(@PathVariable Long imageId, @AuthenticationPrincipal CustomUserDetails principal){

        userImageService.approveImage(imageId, principal);

        return ResponseEntity.noContent().build();
    }

    // Phase 7. 204; idempotent. The photo is no longer served, and its file is deleted after commit (outbox).
    // V14: moderators only, recorded with the moderator and the time.
    @PutMapping("/moderation/images/{imageId}/reject")
    @PreAuthorize("hasRole('MODERATOR')")
    public ResponseEntity<Void> rejectImage(@PathVariable Long imageId, @AuthenticationPrincipal CustomUserDetails principal){

        userImageService.rejectImage(imageId, principal);

        return ResponseEntity.noContent().build();
    }

    // V14: the review history, newest first; optionally one photo's.
    @GetMapping("/moderation/image-reviews")
    @PreAuthorize("hasRole('MODERATOR') or hasRole('MANAGER')")
    public ResponseEntity<Page<PhotoReviewDTO>> getPhotoReviews(@RequestParam(required = false) Long imageId,
                                                                @PageableDefault(page = 0, size = 20) Pageable pageable){

        return ResponseEntity.ok(userImageService.getPhotoReviews(imageId, pageable));
    }
}

package com.datingapp.backend.service;

import java.util.List;
import java.util.Map;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.web.multipart.MultipartFile;

import com.datingapp.backend.dto.ImageDTO;
import com.datingapp.backend.dto.PendingImageDTO;
import com.datingapp.backend.dto.UploadedImagesResponseDTO;
import com.datingapp.backend.model.User;
import com.datingapp.backend.model.UserImage;

public interface UserImageService {
    ImageDTO getImageById(Long imageId);
    List<ImageDTO> findByUserId(Long userId);
    void deleteByUserId(Long userId);
    /** The moderators' queue (PENDING), as DTOs with the owner (Phase 7). */
    Page<PendingImageDTO> getPendingImages(Pageable pageable);
    /**
     * Approves a PENDING photo (V14: recorded with the moderator and the time). Already approved: nothing changes.
     * Rejected: 409 (its file is gone). The row is locked, so concurrent decisions are serialised.
     */
    void approveImage(Long imageId, com.datingapp.backend.security.CustomUserDetails reviewer);
    /**
     * Rejects a photo (Phase 7): the row stays REJECTED so the owner sees what happened, the file is deleted
     * after commit through the outbox, and the URL stops being served at once. Works on PENDING and APPROVED
     * (a takedown); already rejected: nothing changes. V14: recorded with the moderator and the time.
     */
    void rejectImage(Long imageId, com.datingapp.backend.security.CustomUserDetails reviewer);
    /** V14: the review history, newest first; {@code imageId} null for every photo. Staff only. */
    Page<com.datingapp.backend.dto.PhotoReviewDTO> getPhotoReviews(Long imageId, Pageable pageable);
    /**
     * The owner's own photos with their status (Phase 7): APPROVED and PENDING with their URL, REJECTED without
     * one (its file is gone).
     */
    List<ImageDTO> findOwnImages(Long userId);
    UploadedImagesResponseDTO replaceUserImages(Long userId, List<MultipartFile> files);
    Map<Long, List<UserImage>> loadApprovedImages(List<User> users);

    /** F10: the same, by user id (for query projections such as nearby). */
    Map<Long, List<UserImage>> loadApprovedImagesByUserIds(java.util.Collection<Long> userIds);
}

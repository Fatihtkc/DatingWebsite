package com.datingapp.backend.service.impl;

import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.http.HttpStatus;
import com.datingapp.backend.service.StaffNames;
import com.datingapp.backend.service.NotificationService;
import com.datingapp.backend.exception.CodedException;
import com.datingapp.backend.enums.PhotoRejectionReason;
import com.datingapp.backend.enums.NotificationType;
import com.datingapp.backend.exception.BadRequestException;

import com.datingapp.backend.dto.ImageDTO;
import com.datingapp.backend.dto.PendingImageDTO;
import com.datingapp.backend.dto.PhotoReviewDTO;
import com.datingapp.backend.exception.ConflictException;
import com.datingapp.backend.model.PhotoReview;
import com.datingapp.backend.repository.PhotoReviewRepository;
import com.datingapp.backend.security.CustomUserDetails;
import org.springframework.data.domain.PageRequest;
import java.time.Clock;
import java.time.LocalDateTime;
import com.datingapp.backend.dto.UploadedImagesResponseDTO;
import com.datingapp.backend.enums.ModerationStatus;
import com.datingapp.backend.exception.ResourceNotFoundException;
import com.datingapp.backend.exception.UserNotFoundException;
import com.datingapp.backend.mapper.ImageMapper;
import com.datingapp.backend.model.User;
import com.datingapp.backend.model.UserImage;
import com.datingapp.backend.records.BatchUploadResult;
import com.datingapp.backend.service.FileDeletionService;
import com.datingapp.backend.repository.UserImageRepository;
import com.datingapp.backend.repository.UserRepository;
import com.datingapp.backend.service.FileStorageService;
import com.datingapp.backend.service.UserImageService;

import org.springframework.transaction.annotation.Transactional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Slf4j 
@Service
@RequiredArgsConstructor
public class UserImageServiceImpl implements UserImageService {

    private final UserImageRepository userImageRepository;
    private final ImageMapper userImageMapper;
    private final UserRepository userRepository;
    private final FileStorageService storage;
    private final FileDeletionService fileDeletionService;
    private final PhotoReviewRepository photoReviewRepository;
    private final StaffNames staffNames;
    private final NotificationService notificationService;
    private final PlatformTransactionManager transactionManager;
    private final Clock clock;

    @Override
    public ImageDTO getImageById(Long imageId){
        UserImage userImage = userImageRepository.findByIdAndModerationStatus(imageId, ModerationStatus.APPROVED).orElseThrow(() -> new ResourceNotFoundException("Image not found with id: " + imageId));
        return userImageMapper.toDTO(userImage);
    }

    @Override
    public List<ImageDTO> findByUserId(Long userId){

        return userImageRepository.findByUserIdAndModerationStatus(userId, ModerationStatus.APPROVED).stream().map(userImageMapper::toDTO).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public Page<PendingImageDTO> getPendingImages(Pageable pageable){

        return userImageRepository.findQueueWithOwner(ModerationStatus.PENDING, pageable)
            .map(image -> new PendingImageDTO(image.getId(), image.getImageUrl(), image.getModerationStatus(),
                new PendingImageDTO.Owner(image.getUser().getId(), image.getUser().getUsername(), image.getUser().getFirstName())));
    }

    @Override
    @Transactional
    public void rejectImage(Long imageId, PhotoRejectionReason reason, CustomUserDetails reviewer){

        // V14: locked until commit, so two moderators deciding at once are serialised.
        UserImage image = userImageRepository.findByIdForUpdate(imageId).orElseThrow(() -> new ResourceNotFoundException("Image not found"));
        if (image.getModerationStatus() == ModerationStatus.REJECTED){
            return; // idempotent: the file is already scheduled for deletion, nothing new to record
        }
        record(image, ModerationStatus.REJECTED, reason, reviewer);

        // Same transaction as the status: the file is deleted after commit and retried until it is gone.
        // MediaController stops serving it at once (REJECTED), although copies a browser or proxy cached
        // while it was APPROVED can live until their max-age (1 hour) runs out.
        fileDeletionService.schedule(List.of(image.getImageUrl()));
        keepOrDropBadge(image, reason == PhotoRejectionReason.SOMEONE_ELSE);

        notificationService.notify(image.getUser(), NotificationType.PHOTO_REJECTED, imageId, "One of your photos was removed", reason.getText(), true);
    }

    @Override
    @Transactional(readOnly = true)
    public Page<PhotoReviewDTO> getPhotoReviews(Long imageId, Pageable pageable){

        // The query fixes the order (newest first); a client sort is ignored.
        Page<PhotoReview> page = photoReviewRepository.findHistory(imageId, PageRequest.of(pageable.getPageNumber(), pageable.getPageSize()));

        var names = staffNames.load(page.getContent().stream().map(UserImageServiceImpl::reviewerOf).toList());

        return page.map(review -> {
            User owner = review.getUser();
            return new PhotoReviewDTO(review.getId(), review.getImageId(), review.getImageUrl(),
                new PendingImageDTO.Owner(owner.getId(), owner.getUsername(), owner.getFirstName()),
                review.getPreviousStatus(), review.getDecision(), review.getReason(), names.apply(reviewerOf(review)), review.getReviewedAt());
        });
    }

    private static StaffNames.Key reviewerOf(PhotoReview review){
        return new StaffNames.Key(review.getReviewerType(), review.getReviewerId());
    }

    /** V14: the decision on the row and one audit entry, in the caller's transaction. */
    private void record(UserImage image, ModerationStatus decision, PhotoRejectionReason reason, CustomUserDetails reviewer){

        LocalDateTime now = LocalDateTime.now(clock);
        ModerationStatus previous = image.getModerationStatus();

        image.setModerationStatus(decision);
        image.setRejectionReason(reason);
        image.setReviewedAt(now);
        image.setReviewedByType(reviewer.getRole());
        image.setReviewedById(reviewer.getId());
        userImageRepository.save(image);

        PhotoReview review = new PhotoReview();
        review.setImageId(image.getId());
        review.setUser(image.getUser());
        review.setImageUrl(image.getImageUrl());
        review.setPreviousStatus(previous);
        review.setDecision(decision);
        review.setReason(reason);
        review.setReviewerType(reviewer.getRole());
        review.setReviewerId(reviewer.getId());
        review.setReviewedAt(now);
        photoReviewRepository.save(review);
    }

    @Override
    @Transactional(readOnly = true)
    public List<ImageDTO> findOwnImages(Long userId){

        return userImageRepository.findByUserId(userId).stream()
            .map(image -> {
                ImageDTO dto = userImageMapper.toDTO(image);
                if (image.getModerationStatus() == ModerationStatus.REJECTED){
                    dto.setImageUrl(null);
                }
                return dto;
            })
            .toList();
    }

    @Override
    @Transactional
    public void approveImage(Long imageId, CustomUserDetails reviewer){

        // V14: locked until commit, so two moderators deciding at once are serialised.
        UserImage image = userImageRepository.findByIdForUpdate(imageId).orElseThrow(() -> new ResourceNotFoundException("Image not found"));
        switch (image.getModerationStatus()){
            case APPROVED -> { /* idempotent: nothing new to record */ }
            // Its file was deleted with the rejection: approving it would show a photo that no longer exists.
            case REJECTED -> throw new ConflictException("This photo was rejected and removed, so it can't be approved.");
            case PENDING -> record(image, ModerationStatus.APPROVED, null, reviewer);
        }
    }

    /**
     * The files are checked and written before the transaction, so no row stays locked while photos are resized. The
     * member's row is then locked: two uploads at once cannot go over the limit together.
     */
    @Override
    public UploadedImagesResponseDTO addUserImages(Long userId, List<MultipartFile> files){

        if (files == null || files.isEmpty()){
            throw new BadRequestException("At least one file must be uploaded.");
        }
        requireRoom(userId, files.size());

        BatchUploadResult batchResult = storage.storeFiles(files);

        if (batchResult.accepted().isEmpty()){
            throw new BadRequestException("No valid images were uploaded");
        }

        try{
            List<ImageDTO> saved = new TransactionTemplate(transactionManager).execute(status -> {
                User user = lockOwner(userId);
                requireRoom(userId, batchResult.accepted().size());
                int next = userImageRepository.findByUserId(userId).stream().mapToInt(UserImage::getSortOrder).max().orElse(-1) + 1;

                List<UserImage> images = new ArrayList<>();
                for (var result : batchResult.accepted()){
                    UserImage image = new UserImage();
                    image.setUploadedAt(LocalDateTime.now(clock));
                    image.setUser(user);
                    image.setImageUrl(result.url());
                    image.setModerationStatus(result.moderationStatus());
                    image.setSortOrder(next++);
                    images.add(image);
                }
                return userImageRepository.saveAll(images).stream().map(userImageMapper::toDTO).toList();
            });
            return new UploadedImagesResponseDTO(saved, batchResult.rejected());
        } catch (RuntimeException e){
            // No row refers to the new files.
            for (var result : batchResult.accepted()){
                try {
                    storage.deleteFile(result.url());
                } catch (RuntimeException cleanupException){
                    log.error("Failed to cleanup uploaded file: {}", result.url(), cleanupException);
                }
            }
            throw e;
        }
    }

    @Override
    @Transactional
    public void deleteOwnImage(Long userId, Long imageId){

        UserImage image = userImageRepository.findByIdForUpdate(imageId)
            .filter(found -> found.getUser().getId().equals(userId))
            .orElseThrow(() -> new ResourceNotFoundException("Image not found"));
        if (image.getModerationStatus() != ModerationStatus.REJECTED){ // a rejected one has no file any more
            fileDeletionService.schedule(List.of(image.getImageUrl()));
        }
        userImageRepository.delete(image);
        keepOrDropBadge(image, false);
    }

    /**
     * V19: the verified badge says that the photos show this person. It goes when one of them turns out to show someone
     * else, and when no approved photo is left, because the next ones were never compared with a selfie.
     */
    private void keepOrDropBadge(UserImage gone, boolean someoneElse){
        User owner = gone.getUser();
        if (owner.getVerifiedAt() != null && (someoneElse || userImageRepository.findByUserIdAndModerationStatus(owner.getId(), ModerationStatus.APPROVED)
                .stream().allMatch(image -> image.getId().equals(gone.getId())))){
            owner.setVerifiedAt(null);
            userRepository.save(owner);
        }
    }

    @Override
    @Transactional
    public List<ImageDTO> reorderOwnImages(Long userId, List<Long> imageIds){

        lockOwner(userId);
        Map<Long, UserImage> own = userImageRepository.findByUserId(userId).stream().collect(Collectors.toMap(UserImage::getId, image -> image));
        if (imageIds.size() != own.size() || !own.keySet().equals(new HashSet<>(imageIds))){
            throw new ConflictException("Your photos have changed. Reload the page and try again.");
        }
        for (int i = 0; i < imageIds.size(); i++){
            own.get(imageIds.get(i)).setSortOrder(i);
        }
        userImageRepository.saveAllAndFlush(own.values());
        return findOwnImages(userId);
    }

    private User lockOwner(Long userId){
        return userRepository.findByIdForUpdate(userId).filter(found -> !found.isDeleted())
            .orElseThrow(() -> new UserNotFoundException("User not found with id: " + userId));
    }

    private void requireRoom(Long userId, int adding){
        long used = userImageRepository.findByUserId(userId).stream().filter(image -> image.getModerationStatus() != ModerationStatus.REJECTED).count();
        if (used + adding > MAX_PHOTOS){
            throw new CodedException(HttpStatus.CONFLICT, "PHOTO_LIMIT_REACHED", "You can have up to " + MAX_PHOTOS + " photos. Delete some first.");
        }
    }

    @Override
    public Map<Long, List<UserImage>> loadApprovedImagesByUserIds(java.util.Collection<Long> userIds){

        if(userIds.isEmpty()){
            return Map.of();
        }

        return userImageRepository.findImagesByUserIdsAndStatus(userIds, ModerationStatus.APPROVED).stream()
            .collect(Collectors.groupingBy(image -> image.getUser().getId()));
    }

    @Override
    public Map<Long, List<UserImage>> loadApprovedImages(List<User> users){

        if(users.isEmpty()){
            return Map.of();
        }

        List<Long> userIds = users.stream().map(User::getId).toList();

        List<UserImage> images = userImageRepository.findImagesByUserIdsAndStatus(userIds, ModerationStatus.APPROVED);

        return images.stream().collect(Collectors.groupingBy(image -> image.getUser().getId()));
    }
}
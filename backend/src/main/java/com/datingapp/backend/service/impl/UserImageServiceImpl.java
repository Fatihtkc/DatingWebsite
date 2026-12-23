package com.datingapp.backend.service.impl;

import com.datingapp.backend.exception.BadRequestException;

import com.datingapp.backend.dto.ImageDTO;
import com.datingapp.backend.dto.PendingImageDTO;
import com.datingapp.backend.dto.PhotoReviewDTO;
import com.datingapp.backend.enums.Role;
import com.datingapp.backend.exception.ConflictException;
import com.datingapp.backend.model.Manager;
import com.datingapp.backend.model.Moderator;
import com.datingapp.backend.model.PhotoReview;
import com.datingapp.backend.repository.ManagerRepository;
import com.datingapp.backend.repository.ModeratorRepository;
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
import java.util.List;
import java.util.Map;
import java.util.Objects;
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
    private final ModeratorRepository moderatorRepository;
    private final ManagerRepository managerRepository;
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

    @Transactional
    @Override
    public void deleteByUserId(Long userId){

        userImageRepository.deleteAllByUserId(userId);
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
    public void rejectImage(Long imageId, CustomUserDetails reviewer){

        // V14: locked until commit, so two moderators deciding at once are serialised.
        UserImage image = userImageRepository.findByIdForUpdate(imageId).orElseThrow(() -> new ResourceNotFoundException("Image not found"));
        if (image.getModerationStatus() == ModerationStatus.REJECTED){
            return; // idempotent: the file is already scheduled for deletion, nothing new to record
        }
        record(image, ModerationStatus.REJECTED, reviewer);

        // Same transaction as the status: the file is deleted after commit and retried until it is gone.
        // MediaController stops serving it at once (REJECTED), although copies a browser or proxy cached
        // while it was APPROVED can live until their max-age (1 hour) runs out.
        fileDeletionService.schedule(List.of(image.getImageUrl()));
    }

    @Override
    @Transactional(readOnly = true)
    public Page<PhotoReviewDTO> getPhotoReviews(Long imageId, Pageable pageable){

        // The query fixes the order (newest first); a client sort is ignored.
        Page<PhotoReview> page = photoReviewRepository.findHistory(imageId, PageRequest.of(pageable.getPageNumber(), pageable.getPageSize()));

        Map<Long, String> moderatorNames = names(page.getContent(), Role.MODERATOR,
            ids -> moderatorRepository.findAllById(ids).stream().collect(Collectors.toMap(Moderator::getId, m -> fullName(m.getFirstName(), m.getLastName()))));
        Map<Long, String> managerNames = names(page.getContent(), Role.MANAGER,
            ids -> managerRepository.findAllById(ids).stream().collect(Collectors.toMap(Manager::getId, m -> fullName(m.getFirstName(), m.getLastName()))));

        return page.map(review -> {
            Map<Long, String> byId = review.getReviewerType() == Role.MANAGER ? managerNames : moderatorNames;
            User owner = review.getUser();
            return new PhotoReviewDTO(review.getId(), review.getImageId(), review.getImageUrl(),
                new PendingImageDTO.Owner(owner.getId(), owner.getUsername(), owner.getFirstName()),
                review.getPreviousStatus(), review.getDecision(),
                new PhotoReviewDTO.Reviewer(review.getReviewerType(), review.getReviewerId(), byId.get(review.getReviewerId())),
                review.getReviewedAt());
        });
    }

    /** V14: the decision on the row and one audit entry, in the caller's transaction. */
    private void record(UserImage image, ModerationStatus decision, CustomUserDetails reviewer){

        LocalDateTime now = LocalDateTime.now(clock);
        ModerationStatus previous = image.getModerationStatus();

        image.setModerationStatus(decision);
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
        review.setReviewerType(reviewer.getRole());
        review.setReviewerId(reviewer.getId());
        review.setReviewedAt(now);
        photoReviewRepository.save(review);
    }

    private static Map<Long, String> names(List<PhotoReview> reviews, Role type, java.util.function.Function<List<Long>, Map<Long, String>> load){
        List<Long> ids = reviews.stream().filter(review -> review.getReviewerType() == type).map(PhotoReview::getReviewerId).distinct().toList();
        return ids.isEmpty() ? Map.of() : load.apply(ids);
    }

    private static String fullName(String firstName, String lastName){
        String name = ((firstName == null ? "" : firstName) + " " + (lastName == null ? "" : lastName)).trim();
        return name.isEmpty() ? null : name;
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
            case PENDING -> record(image, ModerationStatus.APPROVED, reviewer);
        }
    }

    @Override
    @Transactional
    public UploadedImagesResponseDTO replaceUserImages(Long userId, List<MultipartFile> files){

        if (files == null || files.isEmpty()){
            throw new BadRequestException("At least one file must be uploaded.");
        }

        User user = userRepository.findById(userId).orElseThrow(() -> new UserNotFoundException("User not found with id: " + userId));

        List<UserImage> existingImages = userImageRepository.findByUserId(userId);

        List<String> oldFileUrls = existingImages.stream().map(UserImage::getImageUrl).filter(Objects::nonNull).toList();

        BatchUploadResult batchResult = storage.storeFiles(files);

        if (batchResult.accepted().isEmpty()){
            throw new BadRequestException("No valid images were uploaded");
        }

        List<String> newlyUploaded = new ArrayList<>();

        try{

            List<UserImage> newImages = batchResult.accepted().stream()
                .map(result -> {
                    UserImage img = new UserImage();
                    img.setUser(user);
                    img.setImageUrl(result.url());
                    img.setModerationStatus(result.moderationStatus());
                    return img;
                })
                .toList();

            newlyUploaded = newImages.stream().map(UserImage::getImageUrl).filter(Objects::nonNull).toList();

            userImageRepository.deleteAllByUserId(userId);
                
            List<UserImage> saved = userImageRepository.saveAll(newImages);

            fileDeletionService.schedule(oldFileUrls); // outbox: deleted after commit, retried on failure (Phase 7)

            return new UploadedImagesResponseDTO(saved.stream().map(userImageMapper::toDTO).toList(), batchResult.rejected());

        } catch (Exception e){
            for (String fileUrl : newlyUploaded){
                try {
                    storage.deleteFile(fileUrl);
                } catch (Exception cleanupException){
                    log.error("Failed to cleanup uploaded file: {}", fileUrl, cleanupException);
                }
            }
            throw e;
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
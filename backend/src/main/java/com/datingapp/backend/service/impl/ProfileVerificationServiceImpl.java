package com.datingapp.backend.service.impl;

import com.datingapp.backend.dto.PendingImageDTO;
import com.datingapp.backend.dto.PendingVerificationDTO;
import com.datingapp.backend.dto.user.VerificationDTO;
import com.datingapp.backend.enums.ModerationStatus;
import com.datingapp.backend.enums.NotificationType;
import com.datingapp.backend.enums.VerificationPose;
import com.datingapp.backend.enums.VerificationRejectionReason;
import com.datingapp.backend.enums.VerificationStatus;
import com.datingapp.backend.exception.CodedException;
import com.datingapp.backend.exception.ConflictException;
import com.datingapp.backend.exception.ResourceNotFoundException;
import com.datingapp.backend.exception.UserNotFoundException;
import com.datingapp.backend.mapper.ImageMapper;
import com.datingapp.backend.model.ProfileVerification;
import com.datingapp.backend.model.User;
import com.datingapp.backend.model.UserImage;
import com.datingapp.backend.repository.ProfileVerificationRepository;
import com.datingapp.backend.repository.UserImageRepository;
import com.datingapp.backend.repository.UserRepository;
import com.datingapp.backend.security.CustomUserDetails;
import com.datingapp.backend.service.FileDeletionService;
import com.datingapp.backend.service.FileStorageService;
import com.datingapp.backend.service.NotificationService;
import com.datingapp.backend.service.ProfileVerificationService;
import com.datingapp.backend.service.UserImageService;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Slf4j
@Service
@RequiredArgsConstructor
public class ProfileVerificationServiceImpl implements ProfileVerificationService {

    /** Long enough to take a selfie, too short to have one made. */
    static final Duration POSE_VALID_FOR = Duration.ofMinutes(15);

    private static final SecureRandom RANDOM = new SecureRandom();

    private final ProfileVerificationRepository verifications;
    private final UserRepository userRepository;
    private final UserImageRepository userImageRepository;
    private final UserImageService userImageService;
    private final ImageMapper imageMapper;
    private final FileStorageService storage;
    private final FileDeletionService fileDeletionService;
    private final NotificationService notificationService;
    private final PlatformTransactionManager transactionManager;
    private final Clock clock;

    @Override
    @Transactional(readOnly = true)
    public VerificationDTO current(Long userId){
        User user = userRepository.findById(userId).orElseThrow(() -> new UserNotFoundException("User not found with id: " + userId));
        return toDTO(user, latest(userId).orElse(null));
    }

    @Override
    @Transactional
    public VerificationDTO start(Long userId){

        User user = lockMember(userId);
        requireNothingWaiting(user);
        if (userImageRepository.findByUserIdAndModerationStatus(userId, ModerationStatus.APPROVED).isEmpty()){
            throw conflict("PHOTO_REQUIRED", "You need at least one approved photo first, so that we can compare your selfie with it.");
        }

        ProfileVerification verification = latest(userId).filter(found -> found.getStatus() == VerificationStatus.STARTED)
            .orElseGet(ProfileVerification::new);
        verification.setUser(user);
        verification.setStatus(VerificationStatus.STARTED);
        verification.setPose(anotherPose(verification.getPose()));
        verification.setStartedAt(LocalDateTime.now(clock));

        return toDTO(user, verifications.save(verification));
    }

    private static VerificationPose anotherPose(VerificationPose previous){
        List<VerificationPose> poses = Arrays.stream(VerificationPose.values()).filter(pose -> pose != previous).toList();
        return poses.get(RANDOM.nextInt(poses.size()));
    }

    /** The file is checked and written before the transaction, like a profile photo, so no row stays locked meanwhile. */
    @Override
    public VerificationDTO submit(Long userId, MultipartFile selfie){

        requireStarted(userId);
        String url = storage.storeEvidenceFile(selfie).url(); // never sent to an automatic check; only staff can open it
        try {
            return new TransactionTemplate(transactionManager).execute(status -> {
                User user = lockMember(userId);
                requireNothingWaiting(user);
                ProfileVerification verification = requireStarted(userId);
                verification.setSelfieUrl(url);
                verification.setSubmittedAt(LocalDateTime.now(clock));
                verification.setStatus(VerificationStatus.PENDING);
                return toDTO(user, verifications.save(verification));
            });
        } catch (RuntimeException e){
            try {
                storage.deleteFile(url); // no row refers to it
            } catch (RuntimeException cleanup){
                log.error("Failed to clean up a verification selfie: {}", url, cleanup);
            }
            throw e;
        }
    }

    @Override
    @Transactional(readOnly = true)
    public Page<PendingVerificationDTO> queue(Pageable pageable){

        Page<ProfileVerification> page = verifications.findQueue(PageRequest.of(pageable.getPageNumber(), pageable.getPageSize()));
        Map<Long, List<UserImage>> photos = userImageService.loadApprovedImages(page.getContent().stream().map(ProfileVerification::getUser).toList());

        return page.map(verification -> {
            User user = verification.getUser();
            return new PendingVerificationDTO(verification.getId(), verification.getPose(), verification.getSelfieUrl(), verification.getSubmittedAt(),
                new PendingImageDTO.Owner(user.getId(), user.getUsername(), user.getFirstName()),
                photos.getOrDefault(user.getId(), List.of()).stream().map(imageMapper::toDTO).toList());
        });
    }

    @Override
    @Transactional
    public void approve(Long verificationId, CustomUserDetails moderator){
        ProfileVerification verification = lockForDecision(verificationId);
        if (verification.getStatus() == VerificationStatus.APPROVED){
            return;
        }
        decide(verification, VerificationStatus.APPROVED, null, moderator);

        User user = verification.getUser();
        user.setVerifiedAt(verification.getDecidedAt());
        notificationService.notify(user, NotificationType.VERIFICATION_APPROVED, verificationId, "Your profile is verified",
            "Other members now see the verified badge on your profile.", true);
    }

    @Override
    @Transactional
    public void reject(Long verificationId, VerificationRejectionReason reason, CustomUserDetails moderator){
        ProfileVerification verification = lockForDecision(verificationId);
        if (verification.getStatus() == VerificationStatus.REJECTED){
            return;
        }
        decide(verification, VerificationStatus.REJECTED, reason, moderator);

        notificationService.notify(verification.getUser(), NotificationType.VERIFICATION_REJECTED, verificationId, "We couldn't verify your profile",
            reason.getText() + " You can try again.", true);
    }

    /**
     * The member row first, then the attempt: the order of an account deletion and of a new selfie, so they wait for
     * each other instead of ending in a deadlock.
     */
    private ProfileVerification lockForDecision(Long verificationId){
        Long userId = verifications.findUserIdById(verificationId).orElseThrow(() -> new ResourceNotFoundException("Verification not found"));
        lockMember(userId);
        return verifications.findByIdForUpdate(verificationId).orElseThrow(() -> new ResourceNotFoundException("Verification not found"));
    }

    private void decide(ProfileVerification verification, VerificationStatus decision, VerificationRejectionReason reason, CustomUserDetails moderator){
        if (verification.getStatus() != VerificationStatus.PENDING){
            throw new ConflictException("This selfie was already decided on, or there is none yet.");
        }
        fileDeletionService.schedule(List.of(verification.getSelfieUrl()));
        verification.setSelfieUrl(null);
        verification.setStatus(decision);
        verification.setRejectionReason(reason);
        verification.setReviewerType(moderator.getRole());
        verification.setReviewerId(moderator.getId());
        verification.setDecidedAt(LocalDateTime.now(clock));
        verifications.save(verification);
    }

    private User lockMember(Long userId){
        return userRepository.findByIdForUpdate(userId).filter(found -> !found.isDeleted())
            .orElseThrow(() -> new UserNotFoundException("User not found with id: " + userId));
    }

    private Optional<ProfileVerification> latest(Long userId){
        return verifications.findFirstByUserIdOrderByIdDesc(userId);
    }

    private void requireNothingWaiting(User user){
        if (user.getVerifiedAt() != null){
            throw conflict("ALREADY_VERIFIED", "Your profile is already verified.");
        }
        if (latest(user.getId()).filter(found -> found.getStatus() == VerificationStatus.PENDING).isPresent()){
            throw conflict("VERIFICATION_PENDING", "Your selfie is waiting for a moderator.");
        }
    }

    private ProfileVerification requireStarted(Long userId){
        return latest(userId).filter(found -> found.getStatus() == VerificationStatus.STARTED)
            .filter(found -> found.getStartedAt().plus(POSE_VALID_FOR).isAfter(LocalDateTime.now(clock)))
            .orElseThrow(() -> conflict("VERIFICATION_NOT_STARTED", "Your time for this pose is over. Start again to get a new one."));
    }

    private static CodedException conflict(String code, String message){
        return new CodedException(HttpStatus.CONFLICT, code, message);
    }

    private static VerificationDTO toDTO(User user, ProfileVerification latest){
        boolean verified = user.getVerifiedAt() != null;
        if (latest == null){
            return new VerificationDTO(verified, null, null, null, null);
        }
        boolean started = latest.getStatus() == VerificationStatus.STARTED;
        return new VerificationDTO(verified, latest.getStatus(), started ? latest.getPose() : null,
            started ? latest.getStartedAt().plus(POSE_VALID_FOR) : null, latest.getRejectionReason());
    }
}

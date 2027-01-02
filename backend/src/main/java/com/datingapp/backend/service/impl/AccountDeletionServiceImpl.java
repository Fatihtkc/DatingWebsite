package com.datingapp.backend.service.impl;

import com.datingapp.backend.service.Translations;
import com.datingapp.backend.repository.ProfileVerificationRepository;
import com.datingapp.backend.service.TwoFactorService;
import com.datingapp.backend.repository.MessageRepository;

import com.datingapp.backend.enums.Role;
import com.datingapp.backend.exception.InvalidPasswordException;
import com.datingapp.backend.exception.UserNotFoundException;
import com.datingapp.backend.model.User;
import com.datingapp.backend.model.UserImage;
import com.datingapp.backend.records.ConversationsDeletedEvent;
import com.datingapp.backend.repository.UserImageRepository;
import com.datingapp.backend.repository.UserRepository;
import com.datingapp.backend.service.AccountDeletionService;
import com.datingapp.backend.service.AccountEmailService;
import com.datingapp.backend.service.FileDeletionService;
import com.datingapp.backend.service.RefreshTokenService;

import jakarta.persistence.EntityManager;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import org.locationtech.jts.geom.Coordinate;
import org.locationtech.jts.geom.GeometryFactory;
import org.locationtech.jts.geom.PrecisionModel;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class AccountDeletionServiceImpl implements AccountDeletionService {

    /** The tombstone's fixed date of birth: the column is NOT NULL (V4); nobody ever sees it. */
    static final LocalDate TOMBSTONE_BIRTH_DATE = LocalDate.of(1900, 1, 1);

    /** Rows that belong to the member and go with the account, in an order the foreign keys accept. */
    private static final List<String> OWNED_ROWS = List.of(
        "DELETE FROM user_images WHERE user_id = :id",
        "DELETE FROM photo_reviews WHERE user_id = :id", // V14: the review history goes with the account (owner's decision)
        "DELETE FROM account_decisions WHERE user_id = :id", // V17
        "DELETE FROM profile_verifications WHERE user_id = :id", // V19
        "DELETE FROM ban_appeals WHERE user_id = :id", // V21
        "DELETE FROM user_likes WHERE liker_id = :id OR liked_id = :id",
        "DELETE FROM user_passes WHERE passer_id = :id OR passed_id = :id", // V18
        "DELETE FROM matches WHERE user1_id = :id OR user2_id = :id",
        "DELETE FROM user_blocks WHERE blocker_id = :id OR blocked_id = :id",
        "DELETE FROM notifications WHERE recipient_id = :id",
        "DELETE FROM notification_settings WHERE user_id = :id",
        "DELETE FROM push_devices WHERE user_id = :id", // V12: no device of a deleted account gets anything
        "DELETE FROM push_device_challenges WHERE user_id = :id", // V13
        "DELETE FROM token WHERE user_id = :id",
        // Both people's messages go with the conversation (ON DELETE CASCADE since V2), as the owner decided.
        "DELETE FROM conversations WHERE user1_id = :id OR user2_id = :id");

    private final UserRepository userRepository;
    private final UserImageRepository userImageRepository;
    private final MessageRepository messageRepository;
    private final ProfileVerificationRepository verificationRepository;
    private final PasswordEncoder passwordEncoder;
    private final RefreshTokenService refreshTokenService;
    private final AccountEmailService accountEmailService;
    private final TwoFactorService twoFactorService;
    private final FileDeletionService fileDeletionService;
    private final ApplicationEventPublisher events;
    private final EntityManager entityManager;
    private final Clock clock;

    @Override
    @Transactional
    public void deleteAccount(Long userId, String password){

        // Locked until commit, so a second deletion waits and then sees the tombstone.
        User user = userRepository.findByIdForUpdate(userId)
            .orElseThrow(() -> new UserNotFoundException("User not found with id: " + userId));

        if (user.isDeleted()){
            return;
        }

        if (password == null || !passwordEncoder.matches(password, user.getPassword())){
            throw new InvalidPasswordException("The password is incorrect.");
        }

        List<String> photoFiles = userImageRepository.findByUserId(userId).stream()
            .map(UserImage::getImageUrl).filter(Objects::nonNull).filter(url -> !url.isBlank()).toList();

        @SuppressWarnings("unchecked")
        List<Long> conversationIds = ((List<Number>) entityManager
            .createNativeQuery("SELECT id FROM conversations WHERE user1_id = :id OR user2_id = :id")
            .setParameter("id", userId).getResultList())
            .stream().map(Number::longValue).toList();

        // F8: chat photos of those conversations (both people's) go with them, through the outbox.
        List<String> chatPhotos = conversationIds.isEmpty() ? List.of() : messageRepository.findImageUrlsByConversationIds(conversationIds);

        List<String> selfies = verificationRepository.findSelfieUrlsByUserId(userId);

        for (String statement : OWNED_ROWS){
            entityManager.createNativeQuery(statement).setParameter("id", userId).executeUpdate();
        }

        anonymise(user);
        userRepository.save(user);

        refreshTokenService.revokeAllForAccount(Role.USER, userId);
        twoFactorService.remove(Role.USER, userId);
        accountEmailService.release(Role.USER, userId);

        // After commit: photo files through the outbox, and a notice on every removed conversation's topic.
        fileDeletionService.schedule(photoFiles);
        fileDeletionService.schedule(chatPhotos);
        fileDeletionService.schedule(selfies);
        if (!conversationIds.isEmpty()){
            events.publishEvent(new ConversationsDeletedEvent(conversationIds));
        }

        log.info("Account {} deleted: {} photos, {} conversations removed", userId, photoFiles.size(), conversationIds.size());
    }

    /** Leaves nothing that identifies the person; keeps only the id, the role and the facts of deletion. */
    private void anonymise(User user){
        Long id = user.getId();

        user.setEmail("deleted-" + id + "@deleted.invalid");
        user.setUsername("deleted_" + id);
        user.setPassword(passwordEncoder.encode(UUID.randomUUID().toString()));
        user.setFirstName(null);
        user.setLastName(null);
        user.setBirthDate(TOMBSTONE_BIRTH_DATE);
        user.setGender(null);
        user.setHeight(null);
        user.setBodyType(null);
        user.setDiet(null);
        user.setHobbies(null);
        user.setFavoriteMusic(null);
        user.setWeekendPlans(null);
        user.setLocation(null);
        user.setShorterBio(null);
        user.setRelationshipType(null);
        user.setSmoke(null);
        user.setAlcohol(null);
        // POINT(0 0): no place at all. The row is also excluded from nearby by deleted_at and approved.
        user.setLocationPoint(new GeometryFactory(new PrecisionModel(), 4326).createPoint(new Coordinate(0, 0)));
        user.setApproved(false);
        user.setBanned(false);
        user.setBanReason(null);
        user.setApprovedAt(null);
        user.setLastActiveAt(null);
        user.setLanguage(Translations.ENGLISH);
        user.setVerifiedAt(null);
        user.incrementTokenVersion();
        user.setDeletedAt(LocalDateTime.now(clock));
    }
}

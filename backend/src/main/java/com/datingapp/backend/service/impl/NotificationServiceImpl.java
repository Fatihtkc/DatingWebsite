package com.datingapp.backend.service.impl;

import com.datingapp.backend.dto.notification.NotificationDTO;
import com.datingapp.backend.dto.notification.NotificationSettingsDTO;
import com.datingapp.backend.enums.NotificationType;
import com.datingapp.backend.mapper.NotificationMapper;
import com.datingapp.backend.model.Notification;
import com.datingapp.backend.model.NotificationSettings;
import com.datingapp.backend.model.PushDevice;
import com.datingapp.backend.repository.PushDeviceRepository;
import java.util.LinkedHashSet;
import java.util.List;
import com.datingapp.backend.model.User;
import com.datingapp.backend.records.NotificationPushEvent;
import com.datingapp.backend.repository.NotificationRepository;
import com.datingapp.backend.repository.NotificationSettingsRepository;
import com.datingapp.backend.repository.UserRepository;
import com.datingapp.backend.service.NotificationService;

import lombok.RequiredArgsConstructor;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Optional;

@Service
@RequiredArgsConstructor 
public class NotificationServiceImpl implements NotificationService {

    private final NotificationRepository notificationRepository;
    private final NotificationSettingsRepository settingsRepository;
    private final PushDeviceRepository pushDeviceRepository;
    private final com.datingapp.backend.repository.PushDeviceChallengeRepository challengeRepository;
    // Lazy: PushNotificationServiceImpl depends on this service (to forget refused tokens).
    private final org.springframework.beans.factory.ObjectProvider<com.datingapp.backend.service.PushNotificationService> pushNotificationService;
    private final UserRepository userRepository;
    private final NotificationMapper notificationMapper;
    private final ApplicationEventPublisher eventPublisher;

    /**
     * Phase 9 (root F5): runs inside the caller's transaction (MANDATORY), so the notification row commits or
     * rolls back with the like, match or message that caused it; the push event is published in that same
     * transaction and NotificationPushEventListener sends it only after the commit. Never REQUIRES_NEW: the new
     * transaction would not see the caller's uncommitted rows and would survive its rollback.
     */
    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void notify(User recipient, NotificationType type, Long relatedEntityId, String title, String body, boolean sendPush){

        // A deleted (Phase 8) or banned member gets nothing.
        if (recipient.isDeleted() || recipient.isBanned()){
            return;
        }

        Optional<NotificationSettings> settingsOpt = settingsRepository.findByUserId(recipient.getId());

        if (settingsOpt.isPresent() && !isEnabled(settingsOpt.get(), type)){
            return;
        }

        Notification notification = new Notification();
        notification.setRecipient(recipient);
        notification.setType(type);
        notification.setRelatedEntityId(relatedEntityId);
        notification.setTitle(com.datingapp.backend.service.NotificationTexts.clip(title));
        notification.setBody(com.datingapp.backend.service.NotificationTexts.clip(body));
        notification.setRead(false);
        notification.setCreatedAt(LocalDateTime.now());
        notificationRepository.save(notification);

        if (sendPush){
            eventPublisher.publishEvent(
                new NotificationPushEvent(
                        recipient.getId(),
                        tokensOf(recipient.getId(), settingsOpt),
                        recipient.getLanguage(),
                        title,
                        body,
                        relatedEntityId != null ? relatedEntityId.toString() : null
                )
            );
        }
    }

    @Override
    @Transactional
    public void updateFcmToken(Long userId, String token){

        String hash = hash(token);
        LocalDateTime now = LocalDateTime.now();

        PushDevice device = pushDeviceRepository.findByTokenHash(hash).orElseGet(() -> {
            PushDevice created = new PushDevice();
            created.setToken(token);
            created.setTokenHash(hash);
            created.setCreatedAt(now);
            return created;
        });
        // A shared browser: the token now belongs to whoever turned push on here last.
        device.setUser(userRepository.getReferenceById(userId));
        device.setLastSeenAt(now);
        pushDeviceRepository.save(device);

        // The same token as the old one-token column is never kept twice for another member.
        settingsRepository.findByUserId(userId)
            .filter(settings -> settings.getFcmToken() != null && !settings.getFcmToken().equals(token))
            .ifPresent(settings -> { settings.setFcmToken(null); settingsRepository.save(settings); }); // V12: devices only from now on

        List<PushDevice> devices = pushDeviceRepository.findByUserIdOrderByLastSeenAtDesc(userId);
        if (devices.size() > MAX_DEVICES){
            pushDeviceRepository.deleteAll(devices.subList(MAX_DEVICES, devices.size()));
        }
    }

    /** How long a device code stays usable. */
    static final java.time.Duration CHALLENGE_TTL = java.time.Duration.ofMinutes(5);

    @Override
    @Transactional
    public void registerDevice(Long userId, String token, String proof){

        String tokenHash = hash(token);
        boolean alreadyMine = pushDeviceRepository.findByTokenHash(tokenHash)
            .map(device -> device.getUser().getId().equals(userId))
            .orElse(false);

        if (!alreadyMine){
            com.datingapp.backend.model.PushDeviceChallenge challenge = challengeRepository.findForUpdate(userId, tokenHash)
                .orElseThrow(com.datingapp.backend.exception.DeviceProofRequiredException::new);
            boolean valid = proof != null && !proof.isBlank()
                && challenge.getExpiresAt().isAfter(LocalDateTime.now())
                && java.security.MessageDigest.isEqual(hash(proof).getBytes(java.nio.charset.StandardCharsets.UTF_8),
                    challenge.getCodeHash().getBytes(java.nio.charset.StandardCharsets.UTF_8));
            if (!valid){
                throw new com.datingapp.backend.exception.DeviceProofRequiredException();
            }
            challengeRepository.delete(challenge); // one use
        }

        updateFcmToken(userId, token);
    }

    @Override
    @Transactional
    public void requestDeviceChallenge(Long userId, String token){

        String tokenHash = hash(token);
        byte[] random = new byte[32];
        new java.security.SecureRandom().nextBytes(random);
        String code = java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(random);

        com.datingapp.backend.model.PushDeviceChallenge challenge = challengeRepository.findForUpdate(userId, tokenHash)
            .orElseGet(com.datingapp.backend.model.PushDeviceChallenge::new);
        challenge.setUserId(userId);
        challenge.setTokenHash(tokenHash);
        challenge.setCodeHash(hash(code));
        challenge.setExpiresAt(LocalDateTime.now().plus(CHALLENGE_TTL));
        challengeRepository.save(challenge);

        // Sent while the transaction is open on purpose: if FCM refuses, nothing is kept.
        if (!pushNotificationService.getObject().sendDeviceChallenge(token, code)){
            throw new com.datingapp.backend.exception.PushUnavailableException();
        }
    }

    @Override
    @Transactional
    public void removeFcmToken(Long userId, String token){
        pushDeviceRepository.deleteByUserIdAndTokenHash(userId, hash(token));
        clearLegacyToken(userId, token);
    }

    /** The member's devices (V12) and the old single token, without duplicates. */
    private List<String> tokensOf(Long userId, Optional<NotificationSettings> settings){
        LinkedHashSet<String> tokens = new LinkedHashSet<>();
        for (PushDevice device : pushDeviceRepository.findByUserIdOrderByLastSeenAtDesc(userId)){
            tokens.add(device.getToken());
        }
        settings.map(NotificationSettings::getFcmToken).filter(token -> !token.isBlank()).ifPresent(tokens::add);
        return List.copyOf(tokens);
    }

    private void clearLegacyToken(Long userId, String token){
        settingsRepository.findByUserId(userId)
            .filter(settings -> token.equals(settings.getFcmToken()))
            .ifPresent(settings -> { settings.setFcmToken(null); settingsRepository.save(settings); });
    }

    static String hash(String token){
        try {
            return java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256")
                .digest(token.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException e){
            throw new IllegalStateException(e);
        }
    }

    @Override
    @Transactional(readOnly = true)
    public Page<NotificationDTO> getNotifications(Long userId, Pageable pageable){

        Page<Notification> notifications = notificationRepository.findByRecipientIdOrderByCreatedAtDesc(userId, pageable);

        return notifications.map(notificationMapper::toDTO);
    }

    @Override
    @Transactional(readOnly = true)
    public long getUnreadCount(Long userId){

        return notificationRepository.countByRecipientIdAndIsReadFalse(userId);
    }

    @Override
    @Transactional
    public void markAllAsRead(Long userId){

        notificationRepository.markAllAsRead(userId);
    }

    /** Phase 9 (F4): without a stored row the defaults (all on) are returned, and no row is created. */
    @Override
    @Transactional(readOnly = true)
    public NotificationSettingsDTO getSettings(Long userId){

        return settingsRepository.findByUserId(userId)
            .map(notificationMapper::toDTO)
            .orElseGet(() -> notificationMapper.toDTO(new NotificationSettings()));
    }

    /** Phase 9 (F4): creates the row when missing (was 404 until an FCM token existed); all three values are required. */
    @Override
    @Transactional
    public void updateSettings(Long userId, NotificationSettingsDTO dto){

        NotificationSettings settings = settingsRepository.findByUserId(userId).orElseGet(() -> {
            NotificationSettings created = new NotificationSettings();
            created.setUser(userRepository.getReferenceById(userId));
            return created;
        });

        settings.setMatchNotificationsEnabled(dto.getMatchNotificationsEnabled());
        settings.setMessageNotificationsEnabled(dto.getMessageNotificationsEnabled());
        settings.setLikeNotificationsEnabled(dto.getLikeNotificationsEnabled());

        settingsRepository.save(settings);
    }

    @Override
    @Transactional
    public void clearFcmToken(Long userId, String token){
        // Only the token FCM refused: the member's other devices keep working.
        pushDeviceRepository.deleteByUserIdAndTokenHash(userId, hash(token));
        clearLegacyToken(userId, token);
    }

    private boolean isEnabled(NotificationSettings settings, NotificationType type){
        return switch (type){
            case NEW_MATCH -> settings.isMatchNotificationsEnabled();
            case NEW_MESSAGE -> settings.isMessageNotificationsEnabled();
            case NEW_LIKE -> settings.isLikeNotificationsEnabled();
            case PHOTO_REJECTED, VERIFICATION_APPROVED, VERIFICATION_REJECTED -> true; // about the member's own account: not something to switch off
        };
    }
}
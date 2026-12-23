package com.datingapp.backend.service;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import com.datingapp.backend.dto.notification.NotificationDTO;
import com.datingapp.backend.dto.notification.NotificationSettingsDTO;
import com.datingapp.backend.enums.NotificationType;
import com.datingapp.backend.model.User;

public interface NotificationService {
    /** Writes the notification in the caller's transaction (required) and pushes it only after that commits. */
    void notify(User recipient, NotificationType type, Long relatedEntityId, String title, String body, boolean sendPush);
    /**
     * Registers a browser or device for the member's pushes (V12; was: the one token, replacing any other). A token
     * already registered to another member moves to this one (a shared browser). At most
     * {@value #MAX_DEVICES} devices per member; the least recently registered go first.
     */
    void updateFcmToken(Long userId, String token);

    int MAX_DEVICES = 10;

    /**
     * V13: binds this token to the member, but only with proof that the member's browser holds it: a token already
     * bound to this member needs none (it is renewed); any other one needs the code from
     * {@link #requestDeviceChallenge} (one use, minutes). DeviceProofRequiredException otherwise, so knowing a
     * token (for example another member's) is not enough to take that device over.
     */
    void registerDevice(Long userId, String token, String proof);

    /**
     * V13: sends a one-time code by push to this token, for {@link #registerDevice}. Replaces an earlier pending
     * code for the same member and token. PushUnavailableException when it cannot be sent.
     */
    void requestDeviceChallenge(Long userId, String token);

    /** Removes this device from the member's pushes (on log out). Unknown tokens change nothing. */
    void removeFcmToken(Long userId, String token);
    Page<NotificationDTO> getNotifications(Long userId, Pageable pageable);
    long getUnreadCount(Long userId);
    void markAllAsRead(Long userId);
    NotificationSettingsDTO getSettings(Long userId);
    void updateSettings(Long userId, NotificationSettingsDTO dto);
    /** FCM reported this token as no longer valid: forget it for this member (and nothing else). */
    void clearFcmToken(Long userId, String token);
}
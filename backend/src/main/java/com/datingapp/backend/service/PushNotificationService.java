package com.datingapp.backend.service;

public interface PushNotificationService {

    void send(Long userId,String fcmToken, String title, String body, String relatedEntityId);

    /**
     * V13: a data-only push carrying a one-time code ({@code type: DEVICE_CHALLENGE, code}) to this token, so the
     * browser behind it can prove it holds the token. False when it could not be sent (Firebase off, FCM refused).
     */
    boolean sendDeviceChallenge(String fcmToken, String code);
    
}
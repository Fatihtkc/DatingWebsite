package com.datingapp.backend.service.impl;

import com.datingapp.backend.monitoring.AppMetrics;
import com.datingapp.backend.service.NotificationService;
import com.datingapp.backend.service.PushNotificationService;
import com.google.firebase.FirebaseApp;
import com.google.firebase.messaging.FirebaseMessaging;
import com.google.firebase.messaging.FirebaseMessagingException;
import com.google.firebase.messaging.Message;
import com.google.firebase.messaging.MessagingErrorCode;
import com.google.firebase.messaging.Notification;

import lombok.RequiredArgsConstructor;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor 
public class PushNotificationServiceImpl implements PushNotificationService {

    private static final Logger log = LoggerFactory.getLogger(PushNotificationServiceImpl.class);

    private final NotificationService notificationService;

    @Override
    public void send(Long userId, String fcmToken, String title, String body, String relatedEntityId){

        if(fcmToken == null || fcmToken.isBlank()){
            return;
        }

        // Firebase is not initialised when app.firebase.enabled=false (see FirebaseConfig).
        if(FirebaseApp.getApps().isEmpty()){
            log.debug("Firebase is disabled; skipping push notification for user {}", userId);
            return;
        }

        Message message = Message.builder()
            .setToken(fcmToken)
            .setNotification(Notification.builder().setTitle(title).setBody(body).build())
            .putData("relatedEntityId", relatedEntityId != null ? relatedEntityId : "")
            .build();

        try {
            FirebaseMessaging.getInstance().send(message);
            AppMetrics.push("sent");
        } catch (FirebaseMessagingException e){
            if(isInvalidToken(e)){

                AppMetrics.push("invalid_token");
                notificationService.clearFcmToken(userId, fcmToken);

                log.warn("Removed invalid FCM token for user {}",userId);

            }else{

                AppMetrics.push("failed");
                log.warn("FCM notification failed for user {}: {}",userId,e.getMessage());
            }
        }
    }
    
    @Override
    public boolean sendDeviceChallenge(String fcmToken, String code){

        if(FirebaseApp.getApps().isEmpty()){
            return false;
        }

        // Data only: the service worker hands the code to the open SoulM tab (public/firebase-messaging-sw.js).
        Message message = Message.builder()
            .setToken(fcmToken)
            .putData("type", "DEVICE_CHALLENGE")
            .putData("code", code)
            .build();

        try {
            FirebaseMessaging.getInstance().send(message);
            return true;
        } catch (FirebaseMessagingException e){
            // Neither the token nor the code is logged.
            log.warn("Device challenge could not be sent: {}", e.getMessagingErrorCode());
            return false;
        }
    }

    private boolean isInvalidToken(FirebaseMessagingException e){
        MessagingErrorCode code = e.getMessagingErrorCode();

        return code == MessagingErrorCode.UNREGISTERED || code == MessagingErrorCode.SENDER_ID_MISMATCH;
    }
}
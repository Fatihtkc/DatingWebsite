package com.datingapp.backend.records;

import java.util.List;

/** A push to send after commit: one FCM message per registered device of the member (V12). */
public record NotificationPushEvent(Long userId, List<String> fcmTokens, String language, String title, String body, String relatedEntityId){
}

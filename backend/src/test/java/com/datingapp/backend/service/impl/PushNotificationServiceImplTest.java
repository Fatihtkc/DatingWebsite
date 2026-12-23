package com.datingapp.backend.service.impl;

import com.datingapp.backend.service.NotificationService;
import com.google.firebase.FirebaseApp;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.Mockito.verifyNoInteractions;

@ExtendWith(MockitoExtension.class)
class PushNotificationServiceImplTest {

    @Mock
    private NotificationService notificationService;

    @InjectMocks
    private PushNotificationServiceImpl pushNotificationService;

    @Test
    void skipsPushWhenFirebaseIsNotInitialised(){
        assertThat(FirebaseApp.getApps()).as("tests run with Firebase disabled").isEmpty();

        assertThatCode(() -> pushNotificationService.send(7L, "some-device-token", "title", "body", "42"))
            .doesNotThrowAnyException();

        verifyNoInteractions(notificationService);
    }

    @Test
    void ignoresMissingDeviceToken(){
        assertThatCode(() -> pushNotificationService.send(7L, " ", "title", "body", null))
            .doesNotThrowAnyException();

        verifyNoInteractions(notificationService);
    }
}

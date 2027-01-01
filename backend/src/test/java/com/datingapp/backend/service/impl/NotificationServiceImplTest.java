package com.datingapp.backend.service.impl;

import com.datingapp.backend.dto.notification.NotificationSettingsDTO;
import com.datingapp.backend.enums.NotificationType;
import com.datingapp.backend.mapper.NotificationMapper;
import com.datingapp.backend.model.NotificationSettings;
import com.datingapp.backend.model.User;
import com.datingapp.backend.records.NotificationPushEvent;
import com.datingapp.backend.repository.NotificationRepository;
import com.datingapp.backend.repository.NotificationSettingsRepository;
import com.datingapp.backend.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** Phase 9: notification writes join the caller's transaction (F5); settings have defaults and an upsert (F4). */
@ExtendWith(MockitoExtension.class)
class NotificationServiceImplTest {

    @Mock private NotificationRepository notificationRepository;
    @Mock private NotificationSettingsRepository settingsRepository;
    @Mock private UserRepository userRepository;
    @Spy private NotificationMapper notificationMapper = new NotificationMapper();
    @Mock private ApplicationEventPublisher eventPublisher;
    @Mock private com.datingapp.backend.repository.PushDeviceRepository pushDeviceRepository;
    @Mock private com.datingapp.backend.repository.PushDeviceChallengeRepository challengeRepository;
    @Mock private org.springframework.beans.factory.ObjectProvider<com.datingapp.backend.service.PushNotificationService> pushNotificationService;

    @InjectMocks
    private NotificationServiceImpl service;

    @Test
    void notifyRequiresTheCallersTransaction() throws Exception {
        Transactional tx = NotificationServiceImpl.class
            .getMethod("notify", User.class, NotificationType.class, Long.class, String.class, String.class, boolean.class)
            .getAnnotation(Transactional.class);

        // Never REQUIRES_NEW: that would not see the caller's rows and would outlive its rollback.
        assertThat(tx.propagation()).isEqualTo(Propagation.MANDATORY);
    }

    @Test
    void theRowAndThePushEventAreBothCreatedWithTheStoredToken(){
        NotificationSettings settings = new NotificationSettings();
        settings.setFcmToken("device-token");
        when(settingsRepository.findByUserId(4L)).thenReturn(Optional.of(settings));

        service.notify(member(4L), NotificationType.NEW_MATCH, 9L, "title", "body", true);

        verify(notificationRepository).save(any());
        ArgumentCaptor<NotificationPushEvent> event = ArgumentCaptor.forClass(NotificationPushEvent.class);
        verify(eventPublisher).publishEvent(event.capture());
        assertThat(event.getValue().fcmTokens()).containsExactly("device-token");
        assertThat(event.getValue().userId()).isEqualTo(4L);
    }

    @Test
    void aSwitchedOffTypeWritesNothing(){
        NotificationSettings settings = new NotificationSettings();
        settings.setMessageNotificationsEnabled(false);
        when(settingsRepository.findByUserId(4L)).thenReturn(Optional.of(settings));

        service.notify(member(4L), NotificationType.NEW_MESSAGE, 9L, "title", "body", true);

        verifyNoInteractions(notificationRepository, eventPublisher);
    }

    @Test
    void deletedAndBannedMembersGetNothing(){
        User deleted = member(4L);
        deleted.setDeletedAt(LocalDateTime.now());
        User banned = member(5L);
        banned.setBanned(true);

        service.notify(deleted, NotificationType.NEW_LIKE, 1L, "t", "b", true);
        service.notify(banned, NotificationType.NEW_LIKE, 1L, "t", "b", true);

        verifyNoInteractions(notificationRepository, eventPublisher, settingsRepository);
    }

    @Test
    void withoutAStoredRowTheDefaultsAreReturnedAndNothingIsCreated(){
        when(settingsRepository.findByUserId(4L)).thenReturn(Optional.empty());

        NotificationSettingsDTO dto = service.getSettings(4L);

        assertThat(dto).isEqualTo(new NotificationSettingsDTO(true, true, true));
        verify(settingsRepository, never()).save(any());
    }

    @Test
    void savingSettingsCreatesTheRowWhenMissing(){
        when(settingsRepository.findByUserId(4L)).thenReturn(Optional.empty());
        when(userRepository.getReferenceById(4L)).thenReturn(member(4L));

        service.updateSettings(4L, new NotificationSettingsDTO(false, true, false));

        ArgumentCaptor<NotificationSettings> saved = ArgumentCaptor.forClass(NotificationSettings.class);
        verify(settingsRepository).save(saved.capture());
        assertThat(saved.getValue().getUser().getId()).isEqualTo(4L);
        assertThat(saved.getValue().isMatchNotificationsEnabled()).isFalse();
        assertThat(saved.getValue().isMessageNotificationsEnabled()).isTrue();
        assertThat(saved.getValue().isLikeNotificationsEnabled()).isFalse();
    }

    private static User member(Long id){
        User user = new User();
        user.setId(id);
        return user;
    }
}

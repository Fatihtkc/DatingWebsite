package com.datingapp.backend.service;

import com.datingapp.backend.enums.NotificationType;
import com.datingapp.backend.model.User;
import com.datingapp.backend.repository.UserRepository;
import com.datingapp.backend.support.MySqlIntegrationTest;

import java.sql.PreparedStatement;
import java.sql.Statement;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.datingapp.backend.exception.DeviceProofRequiredException;
import com.datingapp.backend.exception.PushUnavailableException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

/**
 * FCM devices (V12, §14 work phase 7) against MySQL: every browser a member turned push on in gets the push (it
 * used to be the latest one only), a shared browser moves to whoever turned it on last, logging out removes that
 * device at once, a token FCM refuses is forgotten alone, long tokens fit, the old single token still counts,
 * and a deleted account keeps no device. Push sending is a mock.
 */
@MySqlIntegrationTest
class PushDevicesIT {

    @Autowired private NotificationService notificationService;
    @Autowired private AccountDeletionService accountDeletionService;
    @Autowired private UserRepository userRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private PlatformTransactionManager transactionManager;

    @MockitoBean private PushNotificationService pushService;

    private String suffix;
    private long ann;
    private long bob;

    @BeforeEach
    void createMembers(){
        removeTestData();
        suffix = UUID.randomUUID().toString().substring(0, 8);
        ann = insertUser("ann");
        bob = insertUser("bob");
    }

    @AfterEach
    void removeTestData(){
        jdbc.update("DELETE FROM users WHERE username LIKE 'fcm\\_%' OR id IN (?, ?)", ann, bob);
    }

    @Test
    void everyRegisteredDeviceGetsThePush(){
        notificationService.updateFcmToken(ann, "laptop-" + suffix);
        notificationService.updateFcmToken(ann, "phone-" + suffix);

        notifyAnn();

        verify(pushService, timeout(5000)).send(eq(ann), eq("laptop-" + suffix), anyString(), anyString(), anyString());
        verify(pushService, timeout(5000)).send(eq(ann), eq("phone-" + suffix), anyString(), anyString(), anyString());
    }

    @Test
    void aSharedBrowserMovesToWhoeverTurnedPushOnLast(){
        notificationService.updateFcmToken(ann, "shared-" + suffix);
        notificationService.updateFcmToken(bob, "shared-" + suffix);

        assertThat(devicesOf(ann)).isZero();
        assertThat(devicesOf(bob)).isOne();
        notifyAnn();
        verify(pushService, org.mockito.Mockito.after(1500).never()).send(eq(ann), anyString(), anyString(), anyString(), anyString());
    }

    @Test
    void loggingOutRemovesThatDeviceOnlyAndOnlyForItsOwner(){
        notificationService.updateFcmToken(ann, "laptop-" + suffix);
        notificationService.updateFcmToken(ann, "phone-" + suffix);

        notificationService.removeFcmToken(bob, "laptop-" + suffix); // not Bob's: nothing happens
        assertThat(devicesOf(ann)).isEqualTo(2);
        notificationService.removeFcmToken(ann, "laptop-" + suffix);

        assertThat(jdbc.queryForList("SELECT token FROM push_devices WHERE user_id = ?", String.class, ann)).containsExactly("phone-" + suffix);
    }

    @Test
    void aRefusedTokenIsForgottenAloneAndLongTokensFit(){
        String longToken = "x".repeat(600) + suffix;
        notificationService.updateFcmToken(ann, longToken);
        notificationService.updateFcmToken(ann, "phone-" + suffix);

        notificationService.clearFcmToken(ann, longToken);

        assertThat(jdbc.queryForList("SELECT token FROM push_devices WHERE user_id = ?", String.class, ann)).containsExactly("phone-" + suffix);
    }

    @Test
    void aMemberKeepsAtMostTenDevicesTheOldestGoFirst(){
        for (int i = 0; i < 12; i++){
            notificationService.updateFcmToken(ann, "device-" + i + "-" + suffix);
        }

        assertThat(devicesOf(ann)).isEqualTo(NotificationService.MAX_DEVICES);
        assertThat(jdbc.queryForList("SELECT token FROM push_devices WHERE user_id = ?", String.class, ann))
            .doesNotContain("device-0-" + suffix, "device-1-" + suffix).contains("device-11-" + suffix);
    }

    @Test
    void theOldSingleTokenStillCountsWithoutBeingSentTwice(){
        jdbc.update("INSERT INTO notification_settings (user_id, fcm_token, like_notifications_enabled, match_notifications_enabled, "
            + "message_notifications_enabled) VALUES (?, ?, b'1', b'1', b'1')", ann, "legacy-" + suffix);
        notifyAnn();
        verify(pushService, timeout(5000)).send(eq(ann), eq("legacy-" + suffix), anyString(), anyString(), anyString());

        // The same token registered as a device: one push, not two.
        jdbc.update("INSERT INTO push_devices (user_id, token, token_hash, created_at, last_seen_at) VALUES (?, ?, SHA2(?, 256), NOW(6), NOW(6))",
            ann, "legacy-" + suffix, "legacy-" + suffix);
        notifyAnn();
        verify(pushService, timeout(5000).times(2)).send(eq(ann), eq("legacy-" + suffix), anyString(), anyString(), anyString());
    }

    @Test
    void aDeletedAccountKeepsNoDevice(){
        jdbc.update("UPDATE users SET password = ? WHERE id = ?", passwordEncoder.encode("DeleteMe12345"), ann);
        notificationService.updateFcmToken(ann, "laptop-" + suffix);

        accountDeletionService.deleteAccount(ann, "DeleteMe12345");

        assertThat(devicesOf(ann)).isZero();
        verify(pushService, never()).send(eq(ann), anyString(), anyString(), anyString(), anyString());
    }

    // ---------------------------------------------------------------- proof of possession (V13)

    @Test
    void knowingAnotherMembersTokenIsNotEnoughToTakeTheDeviceOver(){
        notificationService.updateFcmToken(ann, "anns-browser-" + suffix);

        assertThatThrownBy(() -> notificationService.registerDevice(bob, "anns-browser-" + suffix, null))
            .isInstanceOf(DeviceProofRequiredException.class);
        assertThatThrownBy(() -> notificationService.registerDevice(bob, "anns-browser-" + suffix, "a-guessed-code"))
            .isInstanceOf(DeviceProofRequiredException.class);

        assertThat(devicesOf(ann)).as("still Ann's").isOne();
        assertThat(devicesOf(bob)).isZero();
    }

    @Test
    void aBrowserThatReceivesTheCodeBindsItsTokenOnceAndTheCodeIsUsedUp(){
        String code = challenge(bob, "shared-browser-" + suffix);
        notificationService.updateFcmToken(ann, "shared-browser-" + suffix); // Ann had it before (a shared browser)

        notificationService.registerDevice(bob, "shared-browser-" + suffix, code);

        assertThat(devicesOf(bob)).isOne();
        assertThat(devicesOf(ann)).as("moved, with proof").isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM push_device_challenges WHERE user_id = ?", Long.class, bob)).isZero();
        // The same token again needs no new proof: it is already Bob's (the token is sent again every session).
        notificationService.registerDevice(bob, "shared-browser-" + suffix, null);
        // But the used code cannot bind it for anyone else.
        assertThatThrownBy(() -> notificationService.registerDevice(ann, "shared-browser-" + suffix, code))
            .isInstanceOf(DeviceProofRequiredException.class);
    }

    @Test
    void aNewTokenNeedsProofTooAndAnExpiredCodeIsRefused(){
        assertThatThrownBy(() -> notificationService.registerDevice(ann, "new-" + suffix, null)).isInstanceOf(DeviceProofRequiredException.class);

        String code = challenge(ann, "new-" + suffix);
        jdbc.update("UPDATE push_device_challenges SET expires_at = NOW(6) - INTERVAL 1 SECOND WHERE user_id = ?", ann);
        assertThatThrownBy(() -> notificationService.registerDevice(ann, "new-" + suffix, code)).isInstanceOf(DeviceProofRequiredException.class);

        String fresh = challenge(ann, "new-" + suffix);
        notificationService.registerDevice(ann, "new-" + suffix, fresh);
        assertThat(devicesOf(ann)).isOne();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM push_device_challenges WHERE user_id = ?", Long.class, ann))
            .as("the used code is gone").isZero();
    }

    @Test
    void whenThePushCannotBeSentNoCodeIsKept(){
        when(pushService.sendDeviceChallenge(anyString(), anyString())).thenReturn(false);

        assertThatThrownBy(() -> notificationService.requestDeviceChallenge(ann, "unreachable-" + suffix)).isInstanceOf(PushUnavailableException.class);

        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM push_device_challenges WHERE user_id = ?", Long.class, ann)).isZero();
    }

    // ---------------------------------------------------------------- helpers

    /** Asks for a code and returns what the push to that token carried. */
    private String challenge(long userId, String token){
        org.mockito.Mockito.reset(pushService);
        when(pushService.sendDeviceChallenge(eq(token), anyString())).thenReturn(true);
        notificationService.requestDeviceChallenge(userId, token);
        org.mockito.ArgumentCaptor<String> code = org.mockito.ArgumentCaptor.forClass(String.class);
        verify(pushService).sendDeviceChallenge(eq(token), code.capture());
        assertThat(jdbc.queryForObject("SELECT code_hash FROM push_device_challenges WHERE user_id = ?", String.class, userId))
            .as("only the hash is stored").isNotEqualTo(code.getValue()).hasSize(64);
        return code.getValue();
    }


    private void notifyAnn(){
        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            User recipient = userRepository.findById(ann).orElseThrow();
            notificationService.notify(recipient, NotificationType.NEW_LIKE, 1L, "New Like!", "Someone likes you!", true);
        });
    }

    private long devicesOf(long userId){
        Long n = jdbc.queryForObject("SELECT COUNT(*) FROM push_devices WHERE user_id = ?", Long.class, userId);
        return n == null ? 0 : n;
    }

    private long insertUser(String who){
        String username = "fcm_" + who + "_" + suffix;
        KeyHolder keys = new GeneratedKeyHolder();
        jdbc.update(connection -> {
            PreparedStatement ps = connection.prepareStatement(
                "INSERT INTO users (birth_date, username, email, password, first_name, last_name, approved, banned, confirmed, personality_score, role, location_point) "
                    + "VALUES ('1990-01-01', ?, ?, 'x', ?, 'Test', b'1', b'0', b'0', 0, 'USER', ST_SRID(POINT(29, 41), 4326))",
                Statement.RETURN_GENERATED_KEYS);
            ps.setString(1, username);
            ps.setString(2, username.replace('_', '-') + "@example.test");
            ps.setString(3, who);
            return ps;
        }, keys);
        return keys.getKey().longValue();
    }
}

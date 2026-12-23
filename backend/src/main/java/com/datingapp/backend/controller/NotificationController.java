package com.datingapp.backend.controller;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import com.datingapp.backend.dto.FcmTokenUpdateDTO;
import com.datingapp.backend.dto.notification.NotificationDTO;
import com.datingapp.backend.dto.notification.NotificationSettingsDTO;
import com.datingapp.backend.security.CustomUserDetails;
import com.datingapp.backend.service.NotificationService;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/api/notifications")
@RequiredArgsConstructor
public class NotificationController {

    private final NotificationService notificationService;


    @PutMapping("/fcm-token")
    @PreAuthorize("isAuthenticated() and hasRole('USER')")
    public ResponseEntity<Void> updateFcmToken(@AuthenticationPrincipal CustomUserDetails principal, @RequestBody @Valid FcmTokenUpdateDTO dto){

        // V13: proof of possession, unless the token is already this member's (428 DEVICE_PROOF_REQUIRED otherwise).
        notificationService.registerDevice(principal.getId(), dto.getToken(), dto.getProof());

        return ResponseEntity.ok().build();
    }

    /** V13: sends this browser a one-time code by push (202), to send back with PUT /fcm-token. 503 PUSH_UNAVAILABLE without push. */
    @PostMapping("/fcm-token/challenge")
    @PreAuthorize("isAuthenticated() and hasRole('USER')")
    public ResponseEntity<Void> requestDeviceChallenge(@AuthenticationPrincipal CustomUserDetails principal, @RequestBody @Valid FcmTokenUpdateDTO dto){

        notificationService.requestDeviceChallenge(principal.getId(), dto.getToken());

        return ResponseEntity.accepted().build();
    }

    /** V12: removes this device from the caller's pushes (the browser calls it on log out). 204, also for an unknown token. */
    @DeleteMapping("/fcm-token")
    @PreAuthorize("isAuthenticated() and hasRole('USER')")
    public ResponseEntity<Void> removeFcmToken(@AuthenticationPrincipal CustomUserDetails principal, @RequestBody @Valid FcmTokenUpdateDTO dto){

        notificationService.removeFcmToken(principal.getId(), dto.getToken());

        return ResponseEntity.noContent().build();
    }


    @GetMapping
    @PreAuthorize("isAuthenticated() and hasRole('USER')")
    public ResponseEntity<Page<NotificationDTO>> getNotifications(@AuthenticationPrincipal CustomUserDetails principal, Pageable pageable){

        return ResponseEntity.ok(notificationService.getNotifications(principal.getId(),pageable));
    }


    @GetMapping("/unread-count")
    @PreAuthorize("isAuthenticated() and hasRole('USER')")
    public ResponseEntity<Long> getUnreadCount(@AuthenticationPrincipal CustomUserDetails principal){

        return ResponseEntity.ok(notificationService.getUnreadCount(principal.getId()));
    }


    @PutMapping("/mark-all-read")
    @PreAuthorize("isAuthenticated() and hasRole('USER')")
    public ResponseEntity<Void> markAllRead(@AuthenticationPrincipal CustomUserDetails principal){

        notificationService.markAllAsRead(principal.getId());

        return ResponseEntity.ok().build();
    }


    @GetMapping("/settings")
    @PreAuthorize("isAuthenticated() and hasRole('USER')")
    public ResponseEntity<NotificationSettingsDTO> getSettings(@AuthenticationPrincipal CustomUserDetails principal){

        return ResponseEntity.ok(notificationService.getSettings(principal.getId()));
    }


    @PutMapping("/settings")
    @PreAuthorize("isAuthenticated() and hasRole('USER')")
    public ResponseEntity<Void> updateSettings(@AuthenticationPrincipal CustomUserDetails principal, @RequestBody @Valid NotificationSettingsDTO dto){

        notificationService.updateSettings(principal.getId(),dto);

        return ResponseEntity.ok().build();
    }
}
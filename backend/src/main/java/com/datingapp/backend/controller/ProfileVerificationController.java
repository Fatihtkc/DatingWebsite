package com.datingapp.backend.controller;

import com.datingapp.backend.dto.user.VerificationDTO;
import com.datingapp.backend.security.CustomUserDetails;
import com.datingapp.backend.service.ProfileVerificationService;

import lombok.RequiredArgsConstructor;

import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

/** The member's own profile verification. The staff side is in ModerationController. */
@RestController
@RequestMapping("/api/users/me/verification")
@RequiredArgsConstructor
public class ProfileVerificationController {

    private final ProfileVerificationService verificationService;

    @GetMapping
    @PreAuthorize("isAuthenticated() and hasRole('USER')")
    public ResponseEntity<VerificationDTO> current(@AuthenticationPrincipal CustomUserDetails principal){
        return ResponseEntity.ok(verificationService.current(principal.getId()));
    }

    @PostMapping
    @PreAuthorize("isAuthenticated() and hasRole('USER')")
    public ResponseEntity<VerificationDTO> start(@AuthenticationPrincipal CustomUserDetails principal){
        return ResponseEntity.ok(verificationService.start(principal.getId()));
    }

    @PostMapping(path = "/selfie", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("isAuthenticated() and hasRole('USER')")
    public ResponseEntity<VerificationDTO> submit(@AuthenticationPrincipal CustomUserDetails principal, @RequestPart("image") MultipartFile image){
        return ResponseEntity.ok(verificationService.submit(principal.getId(), image));
    }
}

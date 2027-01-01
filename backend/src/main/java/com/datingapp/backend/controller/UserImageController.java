package com.datingapp.backend.controller;

import com.datingapp.backend.dto.ImageDTO;
import com.datingapp.backend.dto.UploadedImagesResponseDTO;
import com.datingapp.backend.security.CustomUserDetails;
import com.datingapp.backend.service.UserImageService;
import com.datingapp.backend.service.MemberVisibilityService;
import com.datingapp.backend.enums.Role;

import lombok.RequiredArgsConstructor;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

@RestController
@RequestMapping("/api/users")
@RequiredArgsConstructor
public class UserImageController {

    private final UserImageService userImageService;
    private final MemberVisibilityService memberVisibilityService;

    // Members only (Phase 6a): a moderator's or manager's id would name the member with the same numeric id.
    @GetMapping("/me/images")
    @PreAuthorize("isAuthenticated() and hasRole('USER')")
    public ResponseEntity<List<ImageDTO>> getMyImages(@AuthenticationPrincipal CustomUserDetails principal){
        // Phase 7: every own photo with its status (PENDING ones are served to their owner; REJECTED have no URL).
        return ResponseEntity.ok(userImageService.findOwnImages(principal.getId()));
    }

    // Same visibility as GET /api/users/{id} (Phase 6a): a member gets 404 for someone unapproved, banned or
    // blocked either way. Staff see the approved images of anyone.
    @GetMapping("/{userId}/images")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<List<ImageDTO>> getImagesByUser(@AuthenticationPrincipal CustomUserDetails principal, @PathVariable Long userId){
        if (principal.getRole() == Role.USER){
            memberVisibilityService.requireVisible(userId, principal.getId());
        }
        return ResponseEntity.ok(userImageService.findByUserId(userId));
    }

    @PostMapping(value = "/me/images", consumes = "multipart/form-data")
    @PreAuthorize("isAuthenticated() and hasRole('USER')")
    public ResponseEntity<UploadedImagesResponseDTO> replaceUserImages(@AuthenticationPrincipal CustomUserDetails principal, @RequestPart("images") List<MultipartFile> files){

        UploadedImagesResponseDTO response = userImageService.replaceUserImages(principal.getId(), files);

        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }
}
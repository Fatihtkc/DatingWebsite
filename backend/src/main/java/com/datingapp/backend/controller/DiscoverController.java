package com.datingapp.backend.controller;

import com.datingapp.backend.dto.user.NearbyUserDTO;
import com.datingapp.backend.enums.Gender;
import com.datingapp.backend.enums.RelationshipType;
import com.datingapp.backend.records.NearbyFilter;
import com.datingapp.backend.security.CustomUserDetails;
import com.datingapp.backend.service.DiscoverService;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;

import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/discover")
@RequiredArgsConstructor
public class DiscoverController {

    private final DiscoverService discoverService;

    @GetMapping
    @PreAuthorize("isAuthenticated() and hasRole('USER')")
    public ResponseEntity<List<NearbyUserDTO>> recommend(
        @AuthenticationPrincipal CustomUserDetails principal,
        // Whole km only: a fractional radius would let a client binary-search someone's exact distance.
        // The centre is the caller's stored location; lat/lon request parameters are not accepted.
        @RequestParam(defaultValue = "50") @Min(1) @Max(100) int distanceKm,
        @RequestParam(required = false) @Min(18) @Max(120) Integer minAge,
        @RequestParam(required = false) @Min(18) @Max(120) Integer maxAge,
        @RequestParam(required = false) Gender gender,
        @RequestParam(required = false) RelationshipType relationshipType,
        @RequestParam(defaultValue = "20") @Min(1) @Max(50) int limit){

        return ResponseEntity.ok(discoverService.recommend(principal.getId(), distanceKm,
            new NearbyFilter(minAge, maxAge, gender, relationshipType), limit));
    }

    @PostMapping("/{userId}/pass")
    @PreAuthorize("isAuthenticated() and hasRole('USER')")
    public ResponseEntity<Void> pass(@AuthenticationPrincipal CustomUserDetails principal, @PathVariable Long userId){
        discoverService.pass(principal.getId(), userId);
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/{userId}/pass")
    @PreAuthorize("isAuthenticated() and hasRole('USER')")
    public ResponseEntity<Void> undoPass(@AuthenticationPrincipal CustomUserDetails principal, @PathVariable Long userId){
        discoverService.undoPass(principal.getId(), userId);
        return ResponseEntity.noContent().build();
    }
}

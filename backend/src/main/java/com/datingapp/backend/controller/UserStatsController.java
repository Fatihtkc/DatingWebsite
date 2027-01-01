package com.datingapp.backend.controller;

import com.datingapp.backend.dto.stats.UserStatsDTO;
import com.datingapp.backend.service.UserStatsService;

import lombok.RequiredArgsConstructor;

import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/stats")
@RequiredArgsConstructor
public class UserStatsController{

    private final UserStatsService userStatsService;

    @GetMapping
    // F12: managers too (they had no way to see the figures).
    @PreAuthorize("hasAnyRole('MODERATOR','MANAGER')")
    public ResponseEntity<UserStatsDTO> getStats(){
        return ResponseEntity.ok(userStatsService.getStats());
    }
}
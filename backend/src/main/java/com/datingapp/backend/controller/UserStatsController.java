package com.datingapp.backend.controller;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Max;
import com.datingapp.backend.dto.stats.TeamReportDTO;
import com.datingapp.backend.dto.stats.ActivityReportDTO;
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

    /** Sign-ups, likes, matches and messages per day; {@code days} 7 to 365. */
    @GetMapping("/activity")
    @PreAuthorize("hasRole('MANAGER')")
    public ResponseEntity<ActivityReportDTO> getActivity(@RequestParam(defaultValue = "30") @Min(7) @Max(365) int days){
        return ResponseEntity.ok(userStatsService.activity(days));
    }

    /** Moderation queues and the decisions of each staff member. */
    @GetMapping("/team")
    @PreAuthorize("hasRole('MANAGER')")
    public ResponseEntity<TeamReportDTO> getTeam(@RequestParam(defaultValue = "30") @Min(7) @Max(365) int days){
        return ResponseEntity.ok(userStatsService.team(days));
    }
}
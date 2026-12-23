package com.datingapp.backend.dto.match;

import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

import com.datingapp.backend.dto.user.PublicProfileDTO;

@Data
@NoArgsConstructor
public class MatchDTO {
    private Long id;
    private PublicProfileDTO user;
    private LocalDateTime matchedAt;
}

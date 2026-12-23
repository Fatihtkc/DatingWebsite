package com.datingapp.backend.dto.like;

import java.time.LocalDateTime;

import com.datingapp.backend.dto.user.PublicProfileDTO;

import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
public class UserLikeDTO {
    private Long id;
    private PublicProfileDTO likedUser;
    private LocalDateTime likedAt;
}

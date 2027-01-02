package com.datingapp.backend.dto.user;

import com.datingapp.backend.dto.PhotoReviewDTO;
import com.datingapp.backend.enums.AccountDecisionType;
import com.datingapp.backend.enums.BanReason;

import java.time.LocalDateTime;
import java.util.List;

/** GET /api/moderation/users/{id}: the account as staff see it and its last decisions, newest first. */
public record MemberReviewDTO(UserAdminDTO member, List<Decision> decisions){

    public record Decision(Long id, AccountDecisionType decision, BanReason reason, PhotoReviewDTO.Reviewer reviewer, LocalDateTime decidedAt){}
}

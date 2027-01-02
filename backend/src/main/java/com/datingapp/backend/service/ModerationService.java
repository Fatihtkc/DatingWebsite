package com.datingapp.backend.service;

import com.datingapp.backend.dto.user.MemberReviewDTO;
import com.datingapp.backend.dto.user.UserAdminDTO;
import com.datingapp.backend.enums.BanReason;
import com.datingapp.backend.security.CustomUserDetails;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

public interface ModerationService {

    /** Approves the account and lifts a ban. Recorded with who did it; nothing happens when neither is needed. */
    UserAdminDTO approveUser(Long userId, CustomUserDetails staff);

    /** Bans the account and ends its sessions. Recorded with the reason; an account already banned keeps its reason. */
    /** Lifts a ban without approving an account that never was. */
    void liftBan(Long userId, CustomUserDetails staff);

    UserAdminDTO banUser(Long userId, BanReason reason, CustomUserDetails staff);

    Page<UserAdminDTO> listPendingUsers(Pageable pageable);

    /** The account with every photo and its last decisions. 404 for a missing or deleted member. */
    MemberReviewDTO getMember(Long userId);
}

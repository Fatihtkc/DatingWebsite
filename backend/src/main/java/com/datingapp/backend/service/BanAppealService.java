package com.datingapp.backend.service;

import com.datingapp.backend.dto.BanAppealDTO;
import com.datingapp.backend.security.CustomUserDetails;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

public interface BanAppealService {

    /** One per ban: 409 ALREADY_APPEALED after that, 409 NOT_BANNED when the account is not banned. */
    void submit(Long userId, String message);

    /** The open ones, oldest first. */
    Page<BanAppealDTO> queue(Pageable pageable);

    /** Lifts the ban. */
    void accept(Long appealId, CustomUserDetails staff);

    /** Keeps the ban. 409 OWN_DECISION for the moderator who banned the member: somebody else has to look. */
    void reject(Long appealId, CustomUserDetails staff);

    /** Closes the member's open appeal when the ban is lifted, in the same transaction. */
    void banLifted(Long userId, String email, CustomUserDetails staff);
}

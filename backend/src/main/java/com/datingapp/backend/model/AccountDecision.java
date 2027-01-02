package com.datingapp.backend.model;

import com.datingapp.backend.enums.AccountDecisionType;
import com.datingapp.backend.enums.BanReason;
import com.datingapp.backend.enums.Role;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

/** V17: one approval, ban or lifted ban, written in the transaction that changes the account. */
@Entity
@Table(
    name = "account_decisions",
    indexes = {
        @Index(name = "idx_account_decisions_user", columnList = "user_id, id"),
        @Index(name = "idx_account_decisions_decided_at", columnList = "decided_at, id")
    }
)
@Getter
@Setter
@NoArgsConstructor
public class AccountDecision {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private AccountDecisionType decision;

    /** Set for a ban only. */
    @Enumerated(EnumType.STRING)
    private BanReason reason;

    /** The staff account table (ids repeat across the account tables) and its id. */
    @Enumerated(EnumType.STRING)
    @Column(name = "reviewer_type", nullable = false)
    private Role reviewerType;

    @Column(name = "reviewer_id", nullable = false)
    private Long reviewerId;

    @Column(name = "decided_at", nullable = false)
    private LocalDateTime decidedAt;
}

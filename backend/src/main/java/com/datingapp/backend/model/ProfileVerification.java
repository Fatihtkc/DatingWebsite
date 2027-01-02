package com.datingapp.backend.model;

import com.datingapp.backend.enums.Role;
import com.datingapp.backend.enums.VerificationPose;
import com.datingapp.backend.enums.VerificationRejectionReason;
import com.datingapp.backend.enums.VerificationStatus;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

/** V19: one attempt to verify a profile with a selfie in a given pose. */
@Entity
@Table(
    name = "profile_verifications",
    indexes = {
        @Index(name = "idx_profile_verifications_user", columnList = "user_id, id"),
        @Index(name = "idx_profile_verifications_queue", columnList = "status, submitted_at, id")
    }
)
@Getter
@Setter
@NoArgsConstructor
public class ProfileVerification {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private VerificationStatus status;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private VerificationPose pose;

    @Column(name = "started_at", nullable = false)
    private LocalDateTime startedAt;

    /** Only while PENDING: the file is deleted with the decision. */
    @Column(name = "selfie_url", unique = true)
    private String selfieUrl;

    @Column(name = "submitted_at")
    private LocalDateTime submittedAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "rejection_reason")
    private VerificationRejectionReason rejectionReason;

    /** The staff account table (ids repeat across the account tables) and its id. */
    @Enumerated(EnumType.STRING)
    @Column(name = "reviewer_type")
    private Role reviewerType;

    @Column(name = "reviewer_id")
    private Long reviewerId;

    @Column(name = "decided_at")
    private LocalDateTime decidedAt;
}

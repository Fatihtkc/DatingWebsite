package com.datingapp.backend.model;

import com.datingapp.backend.enums.ModerationStatus;
import com.datingapp.backend.enums.Role;

import jakarta.persistence.*;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.ToString;

import java.time.LocalDateTime;

/**
 * V14: one manual photo decision that changed a photo's status (the audit trail). Written in the same transaction
 * as the status. {@code imageId} is not a foreign key: the history outlives the photo when its owner replaces
 * their photos. Deleted with the member's account (AccountDeletionServiceImpl).
 */
@Entity
@Table(
    name = "photo_reviews",
    indexes = {
        @Index(name = "idx_photo_reviews_reviewed_at", columnList = "reviewed_at, id"),
        @Index(name = "idx_photo_reviews_image", columnList = "image_id"),
        @Index(name = "idx_photo_reviews_user", columnList = "user_id")
    }
)
@Getter
@Setter
@NoArgsConstructor
public class PhotoReview {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "image_id", nullable = false)
    private Long imageId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false)
    @ToString.Exclude
    @EqualsAndHashCode.Exclude
    private User user;

    @Column(name = "image_url", nullable = false)
    private String imageUrl;

    @Enumerated(EnumType.STRING)
    @Column(name = "previous_status", nullable = false)
    private ModerationStatus previousStatus;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private ModerationStatus decision;

    /** V17: set for a rejection. */
    @Enumerated(EnumType.STRING)
    private com.datingapp.backend.enums.PhotoRejectionReason reason;

    /** The staff account table (ids repeat across the account tables) and its id. */
    @Enumerated(EnumType.STRING)
    @Column(name = "reviewer_type", nullable = false)
    private Role reviewerType;

    @Column(name = "reviewer_id", nullable = false)
    private Long reviewerId;

    @Column(name = "reviewed_at", nullable = false)
    private LocalDateTime reviewedAt;
}

package com.datingapp.backend.model;

import com.datingapp.backend.enums.ModerationStatus;
import com.fasterxml.jackson.annotation.JsonIgnore;

import jakarta.persistence.*;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.ToString;
import lombok.AllArgsConstructor;

@Entity
@Table(
    name = "user_images",
    indexes = {
        @Index(name = "idx_user_image_user_id_id", columnList = "user_id, id")
    }
)
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class UserImage {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String imageUrl;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private ModerationStatus moderationStatus = ModerationStatus.PENDING;

    /** V20: null for photos from before. */
    @Column(name = "uploaded_at")
    private java.time.LocalDateTime uploadedAt;

    /** V14: the last manual decision, by which staff account (table and id) and when; null before any. */
    @Column(name = "reviewed_at")
    private java.time.LocalDateTime reviewedAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "reviewed_by_type")
    private com.datingapp.backend.enums.Role reviewedByType;

    @Column(name = "reviewed_by_id")
    private Long reviewedById;

    /** V17: why it was rejected; null for any other status and for rejections from before reasons existed. */
    @Enumerated(EnumType.STRING)
    @Column(name = "rejection_reason")
    private com.datingapp.backend.enums.PhotoRejectionReason rejectionReason;

    /** V17: the owner's order; the lowest is the main photo. */
    @Column(name = "sort_order", nullable = false)
    private int sortOrder;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false)
    @JsonIgnore
    @ToString.Exclude
    @EqualsAndHashCode.Exclude
    private User user;
}

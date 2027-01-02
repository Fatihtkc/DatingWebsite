package com.datingapp.backend.repository;

import com.datingapp.backend.enums.ModerationStatus;
import com.datingapp.backend.model.UserImage;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface UserImageRepository extends JpaRepository<UserImage, Long> {

    @Query("SELECT i FROM UserImage i WHERE i.user.id = :userId AND i.moderationStatus = :moderationStatus ORDER BY i.sortOrder, i.id")
    List<UserImage> findByUserIdAndModerationStatus(@Param("userId") Long userId, @Param("moderationStatus") ModerationStatus moderationStatus);

    Optional<UserImage> findByIdAndModerationStatus(Long imageId, ModerationStatus moderationStatus);

    @Query("SELECT i FROM UserImage i WHERE i.user.id = :userId ORDER BY i.sortOrder, i.id")
    List<UserImage> findByUserId(@Param("userId") Long userId);

    long countByModerationStatus(ModerationStatus moderationStatus);

    Page<UserImage> findByModerationStatus(ModerationStatus moderationStatus, Pageable pageable);

    /** The queue with each photo's owner loaded in the same query (Phase 7), oldest first. */
    @Query(value = "SELECT i FROM UserImage i JOIN FETCH i.user WHERE i.moderationStatus = :status ORDER BY i.id",
           countQuery = "SELECT COUNT(i) FROM UserImage i WHERE i.moderationStatus = :status")
    Page<UserImage> findQueueWithOwner(@Param("status") ModerationStatus status, Pageable pageable);

    /**
     * V14: a photo locked until commit, with its owner, so two moderators deciding at once are serialised: the
     * second sees the first one's decision.
     */
    @Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT i FROM UserImage i JOIN FETCH i.user WHERE i.id = :id")
    Optional<UserImage> findByIdForUpdate(@Param("id") Long id);

    /** The row behind a stored upload URL, for MediaController (Phase 7). */
    Optional<UserImage> findFirstByImageUrl(String imageUrl);
    
    @Query("SELECT i FROM UserImage i WHERE i.user.id IN :userIds AND i.moderationStatus = :status ORDER BY i.sortOrder, i.id")
    List<UserImage> findImagesByUserIdsAndStatus(@Param("userIds") Collection<Long> userIds, @Param("status") ModerationStatus status);
}

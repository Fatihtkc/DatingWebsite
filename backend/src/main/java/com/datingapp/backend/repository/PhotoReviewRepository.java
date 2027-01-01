package com.datingapp.backend.repository;

import com.datingapp.backend.model.PhotoReview;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

/** V14: the photo moderation audit trail. */
@Repository
public interface PhotoReviewRepository extends JpaRepository<PhotoReview, Long> {

    /** Newest first (fixed order), with each photo's owner, optionally for one photo (null: every photo). */
    @Query(value = """
        SELECT r FROM PhotoReview r JOIN FETCH r.user
        WHERE (:imageId IS NULL OR r.imageId = :imageId)
        ORDER BY r.reviewedAt DESC, r.id DESC
        """,
        countQuery = "SELECT COUNT(r) FROM PhotoReview r WHERE (:imageId IS NULL OR r.imageId = :imageId)")
    Page<PhotoReview> findHistory(@Param("imageId") Long imageId, Pageable pageable);

    long countByImageId(Long imageId);
}

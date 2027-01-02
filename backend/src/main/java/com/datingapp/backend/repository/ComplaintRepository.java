package com.datingapp.backend.repository;

import com.datingapp.backend.model.Complaint;
import com.datingapp.backend.projection.ComplaintProjection;

import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import jakarta.persistence.LockModeType;

@Repository
public interface ComplaintRepository extends JpaRepository<Complaint, Long> {

    long countByStatus(com.datingapp.backend.enums.ComplaintStatus status);

    /**
     * The staff list, newest first, optionally one status and (V14) one category ('' for all). LEFT JOINs (F11): a complaint whose member
     * row is gone (V2 ON DELETE SET NULL, before tombstones) is still listed, so the page agrees with the count.
     * The member photos shown next to a complaint are their first photo whatever its status: staff see PENDING ones.
     */
    @Query(value = """
        SELECT
            c.id AS id,
            c.reason AS reason,
            c.complaint_date AS complaintDate,
            c.status AS status,
            c.resolved_at AS resolvedAt,
            c.resolved_by_type AS resolvedByType,
            c.resolved_by_id AS resolvedById,
            c.resolution AS resolution,
            c.resolution_note AS resolutionNote,
            c.category AS category,
            c.message_id AS messageId,
            u1.id AS complainantId,
            u1.username AS complainantUsername,
            u1.first_name AS complainantFirstName,
            u1.last_name AS complainantLastName,
            u1.email AS complainantEmail,
            u1.approved AS complainantApproved,
            u1.banned AS complainantBanned,
            u1.confirmed AS complainantConfirmed,
            u1.personality_score AS complainantPersonalityScore,
            (   SELECT ui1.image_url
                FROM user_images ui1
                WHERE ui1.user_id = u1.id
                ORDER BY ui1.id ASC
                LIMIT 1
            ) AS complainantImageUrl,
            u2.id AS complainedId,
            u2.username AS complainedUsername,
            u2.first_name AS complainedFirstName,
            u2.last_name AS complainedLastName,
            u2.email AS complainedEmail,
            u2.approved AS complainedApproved,
            u2.banned AS complainedBanned,
            u2.confirmed AS complainedConfirmed,
            u2.personality_score AS complainedPersonalityScore,
            (   SELECT ui2.image_url
                FROM user_images ui2
                WHERE ui2.user_id = u2.id
                ORDER BY ui2.id ASC
                LIMIT 1
            ) AS complainedImageUrl
        FROM complaints c
        LEFT JOIN users u1 ON u1.id = c.complainant_id
        LEFT JOIN users u2 ON u2.id = c.complained_id
        WHERE (:status = '' OR c.status = :status)
          AND (:category = '' OR c.category = :category)
        ORDER BY c.complaint_date DESC, c.id DESC
        """,
        countQuery = """
        SELECT COUNT(*)
        FROM complaints c
        WHERE (:status = '' OR c.status = :status)
          AND (:category = '' OR c.category = :category)
        """,
        nativeQuery = true)
    Page<ComplaintProjection> findComplaintProjections(@Param("status") String status, @Param("category") String category, Pageable pageable);

    /** Every status. */
    default Page<ComplaintProjection> findAllComplaintProjections(Pageable pageable){
        return findComplaintProjections("", "", pageable);
    }

    @Query(value = """
        SELECT
            c.id AS id,
            c.reason AS reason,
            c.complaint_date AS complaintDate,
            c.status AS status,
            c.resolved_at AS resolvedAt,
            c.resolved_by_type AS resolvedByType,
            c.resolved_by_id AS resolvedById,
            c.resolution AS resolution,
            c.resolution_note AS resolutionNote,
            c.category AS category,
            c.message_id AS messageId,
            u1.id AS complainantId,
            u1.username AS complainantUsername,
            u1.first_name AS complainantFirstName,
            u1.last_name AS complainantLastName,
            u1.email AS complainantEmail,
            u1.approved AS complainantApproved,
            u1.banned AS complainantBanned,
            u1.confirmed AS complainantConfirmed,
            u1.personality_score AS complainantPersonalityScore,
            (   SELECT ui1.image_url
                FROM user_images ui1
                WHERE ui1.user_id = u1.id
                ORDER BY ui1.id ASC
                LIMIT 1
            ) AS complainantImageUrl,
            u2.id AS complainedId,
            u2.username AS complainedUsername,
            u2.first_name AS complainedFirstName,
            u2.last_name AS complainedLastName,
            u2.email AS complainedEmail,
            u2.approved AS complainedApproved,
            u2.banned AS complainedBanned,
            u2.confirmed AS complainedConfirmed,
            u2.personality_score AS complainedPersonalityScore,
            (   SELECT ui2.image_url
                FROM user_images ui2
                WHERE ui2.user_id = u2.id
                ORDER BY ui2.id ASC
                LIMIT 1
            ) AS complainedImageUrl
        FROM complaints c
        LEFT JOIN users u1 ON u1.id = c.complainant_id
        LEFT JOIN users u2 ON u2.id = c.complained_id
        WHERE c.id = :id
        """,
        nativeQuery = true)
    ComplaintProjection findComplaintProjectionById(@Param("id") Long id);

    /** F11: locked until commit, so two moderators resolving one complaint at once cannot both write. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT c FROM Complaint c WHERE c.id = :id")
    Optional<Complaint> findByIdForUpdate(@Param("id") Long id);

    /** V14: one report per reporter and chat photo (also enforced by uk_complaints_reporter_message). */
    boolean existsByComplainantIdAndMessageId(Long complainantId, Long messageId);
}

package com.datingapp.backend.repository;

import com.datingapp.backend.enums.VerificationStatus;
import com.datingapp.backend.model.ProfileVerification;

import jakarta.persistence.LockModeType;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface ProfileVerificationRepository extends JpaRepository<ProfileVerification, Long> {

    Optional<ProfileVerification> findFirstByUserIdOrderByIdDesc(Long userId);

    /** Locked until commit, so two moderators deciding at once are serialised. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT v FROM ProfileVerification v WHERE v.id = :id")
    Optional<ProfileVerification> findByIdForUpdate(@Param("id") Long id);

    @Query("SELECT v.user.id FROM ProfileVerification v WHERE v.id = :id")
    Optional<Long> findUserIdById(@Param("id") Long id);

    /** Oldest first. Banned and deleted members have nothing to verify. */
    @Query(value = """
        SELECT v FROM ProfileVerification v JOIN FETCH v.user u
        WHERE v.status = com.datingapp.backend.enums.VerificationStatus.PENDING AND u.banned = FALSE AND u.deletedAt IS NULL
        ORDER BY v.submittedAt, v.id
        """,
        countQuery = """
        SELECT COUNT(v) FROM ProfileVerification v
        WHERE v.status = com.datingapp.backend.enums.VerificationStatus.PENDING AND v.user.banned = FALSE AND v.user.deletedAt IS NULL
        """)
    Page<ProfileVerification> findQueue(Pageable pageable);

    boolean existsBySelfieUrlAndStatus(String selfieUrl, VerificationStatus status);

    @Query("SELECT v.selfieUrl FROM ProfileVerification v WHERE v.user.id = :userId AND v.selfieUrl IS NOT NULL")
    List<String> findSelfieUrlsByUserId(@Param("userId") Long userId);
}

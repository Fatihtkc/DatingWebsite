package com.datingapp.backend.repository;

import com.datingapp.backend.model.PushDeviceChallenge;

import java.time.LocalDateTime;
import java.util.Optional;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PushDeviceChallengeRepository extends JpaRepository<PushDeviceChallenge, Long> {

    /** Locked until commit: a code is used once even when two requests carry it at the same moment. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT c FROM PushDeviceChallenge c WHERE c.userId = :userId AND c.tokenHash = :tokenHash")
    Optional<PushDeviceChallenge> findForUpdate(@Param("userId") Long userId, @Param("tokenHash") String tokenHash);

    @Modifying
    @Query("DELETE FROM PushDeviceChallenge c WHERE c.expiresAt < :before")
    int deleteExpiredBefore(@Param("before") LocalDateTime before);
}

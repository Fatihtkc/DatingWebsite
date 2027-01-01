package com.datingapp.backend.repository;

import com.datingapp.backend.model.PushDevice;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PushDeviceRepository extends JpaRepository<PushDevice, Long> {

    Optional<PushDevice> findByTokenHash(String tokenHash);

    /** The member's devices, most recently registered first. */
    List<PushDevice> findByUserIdOrderByLastSeenAtDesc(Long userId);

    @Modifying(flushAutomatically = true)
    @Query("DELETE FROM PushDevice d WHERE d.user.id = :userId AND d.tokenHash = :tokenHash")
    int deleteByUserIdAndTokenHash(@Param("userId") Long userId, @Param("tokenHash") String tokenHash);
}

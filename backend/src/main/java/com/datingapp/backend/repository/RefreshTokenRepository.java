package com.datingapp.backend.repository;

import com.datingapp.backend.enums.Role;
import com.datingapp.backend.model.RefreshToken;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;
import java.time.LocalDateTime;
import java.util.Optional;

public interface RefreshTokenRepository extends JpaRepository<RefreshToken, Long> {

    Optional<RefreshToken> findByTokenHash(String tokenHash);

    /**
     * The token row with a write lock (SELECT ... FOR UPDATE), held until the refresh commits. A second,
     * concurrent refresh with the same token waits, then sees it revoked and is treated as reuse.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from RefreshToken r where r.tokenHash = :tokenHash")
    Optional<RefreshToken> findByTokenHashForUpdate(@Param("tokenHash") String tokenHash);

    @Modifying
    @Query("update RefreshToken r set r.revoked = true where r.familyId = :familyId")
    void revokeFamily(@Param("familyId") String familyId);

    @Modifying
    @Query("update RefreshToken r set r.revoked = true where r.accountType = :accountType and r.accountId = :accountId")
    void revokeAllForAccount(@Param("accountType") Role accountType, @Param("accountId") Long accountId);

    @Modifying
    @Query("delete from RefreshToken r where r.expiryDate < :now")
    void deleteExpired(@Param("now") LocalDateTime now);
}

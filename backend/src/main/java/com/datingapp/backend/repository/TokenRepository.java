package com.datingapp.backend.repository;

import com.datingapp.backend.enums.Role;
import com.datingapp.backend.model.Token;

import java.time.LocalDateTime;
import java.util.Optional;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface TokenRepository extends JpaRepository<Token, String> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT t FROM Token t WHERE t.hashToken = :tokenHash AND t.type = :type")
    Optional<Token> findByHashTokenAndTypeForUpdate(@Param("tokenHash") String tokenHash, @Param("type") Token.TokenType type);

    /** F12: every pending token of one account (on a reset, an e-mail change or when a staff account is removed). */
    @Modifying(flushAutomatically = true)
    @Query("DELETE FROM Token t WHERE t.accountType = :accountType AND t.accountId = :accountId")
    int deleteByAccount(@Param("accountType") Role accountType, @Param("accountId") Long accountId);

    /** Expired tokens (the nightly cleanup). */
    @Modifying
    @Query("DELETE FROM Token t WHERE t.expiryDate < :before")
    int deleteExpiredBefore(@Param("before") LocalDateTime before);
}

package com.datingapp.backend.repository;

import com.datingapp.backend.enums.Role;
import com.datingapp.backend.model.AccountEmail;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface AccountEmailRepository extends JpaRepository<AccountEmail, String> {

    Optional<AccountEmail> findByAccountTypeAndAccountId(Role accountType, Long accountId);

    @Modifying
    @Query("delete from AccountEmail a where a.accountType = :accountType and a.accountId = :accountId")
    int deleteByAccount(@Param("accountType") Role accountType, @Param("accountId") Long accountId);
}

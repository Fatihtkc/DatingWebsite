package com.datingapp.backend.repository;

import com.datingapp.backend.model.Manager;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface ManagerRepository extends JpaRepository<Manager, Long> {

    Optional<Manager> findByEmail(String email);

    /** Case-insensitive, for the cross-table e-mail uniqueness check (Phase 5). */
    Optional<Manager> findFirstByEmailIgnoreCase(String email);

    Optional<Manager> findByPhone(String phone);

    /** Phase 7: whether a staff photo has this (relative) URL, for MediaController. */
    boolean existsByImageUrl(String imageUrl);

    @Query("SELECT m FROM Manager m WHERE LOWER(CONCAT(m.firstName, ' ', m.lastName)) LIKE LOWER(CONCAT('%', :name, '%'))")
    Page<Manager> searchByFullName(@Param("name") String name, Pageable page);

    /** PasswordMigrationConfig (F12): only rows that do not look like a BCrypt hash. */
    java.util.List<com.datingapp.backend.model.Manager> findByPasswordNotLike(String pattern);
}

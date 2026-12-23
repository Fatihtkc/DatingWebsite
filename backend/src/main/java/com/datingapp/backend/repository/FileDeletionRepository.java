package com.datingapp.backend.repository;

import com.datingapp.backend.model.FileDeletion;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;

public interface FileDeletionRepository extends JpaRepository<FileDeletion, Long> {

    /** Rows whose retry is due and that have not used up their attempts, oldest first. */
    @Query("select f.id from FileDeletion f where f.nextAttemptAt <= :now and f.attempts < :maxAttempts order by f.nextAttemptAt")
    List<Long> findDueIds(@Param("now") LocalDateTime now, @Param("maxAttempts") int maxAttempts, Pageable page);

    /** Rows that gave up and are left for a person (reported by the retry job). */
    @Query("select count(f) from FileDeletion f where f.attempts >= :maxAttempts")
    long countExhausted(@Param("maxAttempts") int maxAttempts);
}

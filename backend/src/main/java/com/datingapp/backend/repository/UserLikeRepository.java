package com.datingapp.backend.repository;

import com.datingapp.backend.model.UserLike;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import java.util.Optional;

@Repository
public interface UserLikeRepository extends JpaRepository<UserLike, Long> {

    Page<UserLike> findByLikerId(Long likerId, Pageable pageable);

    /** The caller's likes of members they may still see (Phase 6a: approved, not banned, no block either way). */
    // The liked member is fetched with the like (2026-12-24): mapping the page read each one with its own SELECT
    // (an N+1 bounded by the page size). A to-one fetch join keeps the paging in SQL. LikeQueryCountIT pins it.
    @Query(value = """
        SELECT l FROM UserLike l JOIN FETCH l.liked u
        WHERE l.liker.id = :likerId AND u.approved = TRUE AND u.banned = FALSE AND u.deletedAt IS NULL
        AND NOT EXISTS (SELECT b FROM UserBlock b
                        WHERE (b.blocker.id = :likerId AND b.blocked.id = u.id)
                           OR (b.blocker.id = u.id AND b.blocked.id = :likerId))
        """,
        countQuery = """
        SELECT COUNT(l) FROM UserLike l JOIN l.liked u
        WHERE l.liker.id = :likerId AND u.approved = TRUE AND u.banned = FALSE AND u.deletedAt IS NULL
        AND NOT EXISTS (SELECT b FROM UserBlock b
                        WHERE (b.blocker.id = :likerId AND b.blocked.id = u.id)
                           OR (b.blocker.id = u.id AND b.blocked.id = :likerId))
        """)
    Page<UserLike> findVisibleByLikerId(@Param("likerId") Long likerId, Pageable pageable);

    Optional<UserLike> findByLikerIdAndLikedId(Long likerId, Long likedId);

    Optional<UserLike> findByIdAndLikerId(Long id, Long likerId);

    /** Phase 9: both likes between two members (unmatch and block), so an old match cannot come back. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("DELETE FROM UserLike l WHERE (l.liker.id = :a AND l.liked.id = :b) OR (l.liker.id = :b AND l.liked.id = :a)")
    int deleteBetween(@Param("a") Long a, @Param("b") Long b);
}

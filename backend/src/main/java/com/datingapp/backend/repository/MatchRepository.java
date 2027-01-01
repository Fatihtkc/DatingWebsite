package com.datingapp.backend.repository;

import com.datingapp.backend.model.Match;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import java.util.List;
import java.util.Optional;

@Repository
public interface MatchRepository extends JpaRepository<Match, Long> {

    @Query("SELECT m FROM Match m WHERE m.user1.id = :userId OR m.user2.id = :userId")
    Page<Match> findByUserId(@Param("userId") Long userId, Pageable pageable);

    /**
     * The caller's matches whose other member is still visible (Phase 6a: approved and not banned; a block
     * already deletes the match, but is checked too).
     */
    // Both members are fetched with the match (2026-12-24): mapping the page read the other member with its own
    // SELECT per match. To-one fetch joins keep the paging in SQL. LikeQueryCountIT pins it.
    @Query(value = """
        SELECT m FROM Match m JOIN FETCH m.user1 a JOIN FETCH m.user2 c
        WHERE (a.id = :userId AND c.approved = TRUE AND c.banned = FALSE AND c.deletedAt IS NULL
               AND NOT EXISTS (SELECT b FROM UserBlock b WHERE (b.blocker.id = a.id AND b.blocked.id = c.id) OR (b.blocker.id = c.id AND b.blocked.id = a.id)))
           OR (c.id = :userId AND a.approved = TRUE AND a.banned = FALSE AND a.deletedAt IS NULL
               AND NOT EXISTS (SELECT b FROM UserBlock b WHERE (b.blocker.id = a.id AND b.blocked.id = c.id) OR (b.blocker.id = c.id AND b.blocked.id = a.id)))
        """,
        countQuery = """
        SELECT COUNT(m) FROM Match m JOIN m.user1 a JOIN m.user2 c
        WHERE (a.id = :userId AND c.approved = TRUE AND c.banned = FALSE AND c.deletedAt IS NULL
               AND NOT EXISTS (SELECT b FROM UserBlock b WHERE (b.blocker.id = a.id AND b.blocked.id = c.id) OR (b.blocker.id = c.id AND b.blocked.id = a.id)))
           OR (c.id = :userId AND a.approved = TRUE AND a.banned = FALSE AND a.deletedAt IS NULL
               AND NOT EXISTS (SELECT b FROM UserBlock b WHERE (b.blocker.id = a.id AND b.blocked.id = c.id) OR (b.blocker.id = c.id AND b.blocked.id = a.id)))
        """)
    Page<Match> findVisibleByUserId(@Param("userId") Long userId, Pageable pageable);

    Optional<Match> findByUser1IdAndUser2Id(Long user1Id, Long user2Id);

    /** F8: which of the given members the user is matched with (one query for a page of conversations). */
    @Query("""
        SELECT CASE WHEN m.user1.id = :userId THEN m.user2.id ELSE m.user1.id END FROM Match m
        WHERE (m.user1.id = :userId AND m.user2.id IN :others) OR (m.user2.id = :userId AND m.user1.id IN :others)
        """)
    List<Long> findMatchedAmong(@Param("userId") Long userId, @Param("others") java.util.Collection<Long> others);

    /** Phase 9: the match between two members, whichever order it was stored in. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("DELETE FROM Match m WHERE (m.user1.id = :a AND m.user2.id = :b) OR (m.user1.id = :b AND m.user2.id = :a)")
    int deleteBetween(@Param("a") Long a, @Param("b") Long b);
}

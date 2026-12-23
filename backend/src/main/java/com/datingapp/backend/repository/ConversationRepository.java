package com.datingapp.backend.repository;

import com.datingapp.backend.model.Conversation;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

@Repository
public interface ConversationRepository extends JpaRepository<Conversation, Long> {

    Optional<Conversation> findByUser1IdAndUser2Id(Long user1Id,Long user2Id);

    @Query("SELECT CASE WHEN COUNT(c) > 0 THEN true ELSE false END FROM Conversation c WHERE c.id = :conversationId AND (c.user1.id = :userId OR c.user2.id = :userId)")
    boolean existsByIdAndUserId(@Param("conversationId") Long conversationId, @Param("userId") Long userId);

    /**
     * Phase 9: the caller is a member and there is no block between the two members (either way). Used for the
     * STOMP SUBSCRIBE check; conversations left over from before blocks deleted them stay unreachable.
     */
    @Query("""
        SELECT CASE WHEN COUNT(c) > 0 THEN true ELSE false END FROM Conversation c
        WHERE c.id = :conversationId AND (c.user1.id = :userId OR c.user2.id = :userId)
          AND NOT EXISTS (SELECT 1 FROM UserBlock b
                          WHERE (b.blocker = c.user1 AND b.blocked = c.user2) OR (b.blocker = c.user2 AND b.blocked = c.user1))
        """)
    boolean existsAccessibleByIdAndUserId(@Param("conversationId") Long conversationId, @Param("userId") Long userId);

    /**
     * The caller's conversations (F8) whose other member is still visible (approved, not banned, not deleted) and
     * with no block either way, the most recently active first (last message, else creation). Read-only ones
     * (after an unmatch) are included: they can still be opened and read. The order is fixed: callers pass an
     * unsorted Pageable.
     */
    @Query(value = """
        SELECT c FROM Conversation c JOIN FETCH c.user1 a JOIN FETCH c.user2 b
        WHERE ((a.id = :userId AND b.approved = TRUE AND b.banned = FALSE AND b.deletedAt IS NULL)
            OR (b.id = :userId AND a.approved = TRUE AND a.banned = FALSE AND a.deletedAt IS NULL))
          AND NOT EXISTS (SELECT 1 FROM UserBlock k WHERE (k.blocker.id = a.id AND k.blocked.id = b.id) OR (k.blocker.id = b.id AND k.blocked.id = a.id))
        ORDER BY COALESCE(c.lastMessageAt, c.createdAt) DESC, c.id DESC
        """,
        countQuery = """
        SELECT COUNT(c) FROM Conversation c JOIN c.user1 a JOIN c.user2 b
        WHERE ((a.id = :userId AND b.approved = TRUE AND b.banned = FALSE AND b.deletedAt IS NULL)
            OR (b.id = :userId AND a.approved = TRUE AND a.banned = FALSE AND a.deletedAt IS NULL))
          AND NOT EXISTS (SELECT 1 FROM UserBlock k WHERE (k.blocker.id = a.id AND k.blocked.id = b.id) OR (k.blocker.id = b.id AND k.blocked.id = a.id))
        """)
    Page<Conversation> findVisibleByUserId(@Param("userId") Long userId, Pageable pageable);

    /**
     * F8: the row locked until commit. Every write to a conversation (a message, a photo, "mark as read") takes this
     * lock first, so concurrent writes run one after the other instead of deadlocking: inserting a message takes a
     * shared lock on the conversation through its foreign key, and two senders then both waited to update it.
     */
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT c FROM Conversation c WHERE c.id = :id")
    Optional<Conversation> findByIdForUpdate(@Param("id") Long id);

    /** Phase 9: removes the two members' conversation; its messages go with it (V2 ON DELETE CASCADE). */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("DELETE FROM Conversation c WHERE (c.user1.id = :a AND c.user2.id = :b) OR (c.user1.id = :b AND c.user2.id = :a)")
    int deleteBetween(@Param("a") Long a, @Param("b") Long b);
}

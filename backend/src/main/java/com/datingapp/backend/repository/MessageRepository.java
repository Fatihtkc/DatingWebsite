package com.datingapp.backend.repository;

import com.datingapp.backend.model.Message;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface MessageRepository extends JpaRepository<Message, Long> {

    Page<Message> findByConversationIdOrderBySentAtDesc(Long conversationId, Pageable pageable);

    /**
     * The newest message of each given conversation (ids grow with the send time). Two indexed reads: the ids from
     * idx_message_conversation_sent_at, then the rows by primary key. Audit 2026-12-22: the former single query
     * ({@code WHERE m.id IN (SELECT MAX(x.id) ... GROUP BY ...)}) made MySQL scan the whole messages table for every
     * conversation list (EXPLAIN: type ALL, 5,593 rows with 5,633 messages), so its cost grew with every message sent
     * by anyone. MessageQueryPlanIT pins the plan.
     */
    default List<Message> findLatestByConversationIds(Collection<Long> conversationIds){
        if (conversationIds == null || conversationIds.isEmpty()){
            return List.of();
        }
        List<Long> latest = findLatestIdsByConversationIds(conversationIds);
        return latest.isEmpty() ? List.of() : findAllById(latest);
    }

    @Query("SELECT MAX(x.id) FROM Message x WHERE x.conversation.id IN :conversationIds GROUP BY x.conversation.id")
    List<Long> findLatestIdsByConversationIds(@Param("conversationIds") Collection<Long> conversationIds);

    /** Per conversation: how many messages the reader has not read yet (sent by the other member). Rows: [conversationId, count]. */
    @Query("""
        SELECT m.conversation.id, COUNT(m) FROM Message m
        WHERE m.conversation.id IN :conversationIds AND m.sender.id <> :readerId AND m.isRead = FALSE AND m.deletedAt IS NULL
        GROUP BY m.conversation.id
        """)
    List<Object[]> countUnreadByConversation(@Param("conversationIds") Collection<Long> conversationIds, @Param("readerId") Long readerId);

    /**
     * Every unread message for the reader in conversations they can still reach: the other member visible
     * (approved, not banned, not deleted) and no block either way. Same rule as the conversation list.
     */
    @Query("""
        SELECT COUNT(m) FROM Message m JOIN m.conversation c JOIN c.user1 a JOIN c.user2 b
        WHERE m.isRead = FALSE AND m.sender.id <> :readerId AND m.deletedAt IS NULL
          AND ((a.id = :readerId AND b.approved = TRUE AND b.banned = FALSE AND b.deletedAt IS NULL)
            OR (b.id = :readerId AND a.approved = TRUE AND a.banned = FALSE AND a.deletedAt IS NULL))
          AND NOT EXISTS (SELECT 1 FROM UserBlock k WHERE (k.blocker.id = a.id AND k.blocked.id = b.id) OR (k.blocker.id = b.id AND k.blocked.id = a.id))
        """)
    long countUnreadForReader(@Param("readerId") Long readerId);

    /** Marks the other member's messages in the conversation as read. Returns how many changed. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE Message m SET m.isRead = TRUE WHERE m.conversation.id = :conversationId AND m.sender.id <> :readerId AND m.isRead = FALSE")
    int markReadBy(@Param("conversationId") Long conversationId, @Param("readerId") Long readerId);

    /** The newest message the reader received in the conversation (for the read receipt), if any. */
    @Query("SELECT MAX(m.id) FROM Message m WHERE m.conversation.id = :conversationId AND m.sender.id <> :readerId")
    Optional<Long> findLastReceivedId(@Param("conversationId") Long conversationId, @Param("readerId") Long readerId);

    /** V15: a message with its conversation and sender, for an edit or a delete (the conversation row is locked first). */
    // A locking read: under REPEATABLE READ a plain read could return the snapshot from before a concurrent change.
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT m FROM Message m JOIN FETCH m.conversation JOIN FETCH m.sender WHERE m.id = :id")
    Optional<Message> findForChange(@Param("id") Long id);

    /** V15: the conversation a message belongs to (read before that conversation's row is locked). */
    @Query("SELECT m.conversation.id FROM Message m WHERE m.id = :id")
    Optional<Long> findConversationIdOf(@Param("id") Long id);

    /** The photo message behind a stored upload, with its conversation (media access check). */
    @Query("SELECT m FROM Message m JOIN FETCH m.conversation WHERE m.imageUrl = :imageUrl")
    Optional<Message> findByImageUrl(@Param("imageUrl") String imageUrl);

    /** Photo files of the given conversations, to hand to the deletion outbox before the conversations go. */
    @Query("SELECT m.imageUrl FROM Message m WHERE m.conversation.id IN :conversationIds AND m.imageUrl IS NOT NULL")
    List<String> findImageUrlsByConversationIds(@Param("conversationIds") Collection<Long> conversationIds);
}

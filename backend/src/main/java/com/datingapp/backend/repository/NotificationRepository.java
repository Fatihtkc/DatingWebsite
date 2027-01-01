package com.datingapp.backend.repository;

import com.datingapp.backend.model.Notification;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface NotificationRepository extends JpaRepository<Notification, Long> {

    Page<Notification> findByRecipientIdOrderByCreatedAtDesc(Long recipientId, Pageable pageable);

    long countByRecipientIdAndIsReadFalse(Long recipientId);

    /** V15: the notification text of one message follows its edit or delete (it quotes the message). */
    @Modifying(flushAutomatically = true)
    @Query("UPDATE Notification n SET n.body = :body WHERE n.type = com.datingapp.backend.enums.NotificationType.NEW_MESSAGE AND n.relatedEntityId = :messageId")
    int updateMessageBody(@Param("messageId") Long messageId, @Param("body") String body);

    @Modifying
    @Query("UPDATE Notification n SET n.isRead = true WHERE n.recipient.id = :userId AND n.isRead = false")
    void markAllAsRead(@Param("userId") Long userId);
}
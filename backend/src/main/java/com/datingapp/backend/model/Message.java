package com.datingapp.backend.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.AllArgsConstructor;
import java.time.LocalDateTime;

@Entity
@Table(
    name = "messages",
    indexes = {
        @Index(name = "idx_message_conversation_sent_at", columnList = "conversation_id, sent_at")
    }
)
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class Message {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "conversation_id", nullable = false)
    private Conversation conversation;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "sender_id", nullable = false)
    private User sender;
    
    @Column(nullable = false, length = 2000)
    private String content;

    @Column(nullable = false)
    private LocalDateTime sentAt;

    @Column(nullable = false)
    private Boolean isImage;

    @Column(nullable = false)
    private Boolean isRead = false;

    /** V9: the stored upload of a photo message (server-written only); null for text and for older messages. */
    @Column(name = "image_url", length = 255, unique = true)
    private String imageUrl;

    /** V15: when the sender last edited the text; null when never edited. */
    @Column(name = "edited_at")
    private LocalDateTime editedAt;

    /** V15: soft delete. Set together with an emptied content and no image URL; the row keeps its place. */
    @Column(name = "deleted_at")
    private LocalDateTime deletedAt;

    public boolean isDeleted(){
        return deletedAt != null;
    }
}

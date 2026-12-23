package com.datingapp.backend.dto.message;

import com.datingapp.backend.dto.user.PublicProfileDTO;

import java.time.LocalDateTime;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * One entry of GET /api/conversations (F8): the other member (age, never the date of birth), the newest message,
 * how many messages the caller has not read, and whether the two are still matched (false: read-only).
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class ConversationSummaryDTO {

    private Long id;
    private PublicProfileDTO otherUser;
    /** Null while the conversation has no message. */
    private LastMessageDTO lastMessage;
    private LocalDateTime lastMessageAt;
    private long unreadCount;
    private boolean matched;

    /** The newest message, as a preview: a photo message carries no URL here, only {@code isImage: true}. */
    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class LastMessageDTO {
        private Long id;
        private Long senderId;
        /** At most {@value ConversationSummaryDTO#PREVIEW_LENGTH} characters; empty for a photo. */
        private String preview;
        private Boolean isImage;
        private LocalDateTime sentAt;
        /** V15: the newest message was deleted by its sender (preview empty, isImage false). */
        private boolean deleted;
    }

    public static final int PREVIEW_LENGTH = 120;
}

package com.datingapp.backend.dto.message;

import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Data
@NoArgsConstructor
public class GetMessageDTO {
    private Long id;
    private Long conversationId;
    private Long senderId;
    private String content;
    private LocalDateTime sentAt;
    private Boolean isImage;
    private Boolean isRead;
    /** V15: when the sender last edited the text; null when never edited. */
    private LocalDateTime editedAt;
    /** V15: deleted by the sender. Then content is empty and isImage false; the message only keeps its place. */
    private boolean deleted;
    /**
     * F8: the id the sender's client gave this message (SendMessageDTO.clientMessageId), echoed once in the live
     * broadcast so that client can settle exactly its pending copy. Never stored: null in the history.
     */
    private String clientMessageId;
}

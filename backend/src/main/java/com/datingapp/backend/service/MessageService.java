package com.datingapp.backend.service;

import com.datingapp.backend.dto.message.GetMessageDTO;
import com.datingapp.backend.dto.message.SendMessageDTO;
import com.datingapp.backend.security.CustomUserDetails;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.web.multipart.MultipartFile;

public interface MessageService {

    /**
     * A text message (STOMP SEND). Refusals: ResourceNotFoundException (no conversation, not a member, a block),
     * MessagingRefusedException (sender banned, recipient unavailable, not matched), and
     * FieldValidationException on isImage for isImage=true (photos use {@link #sendPhoto}).
     */
    GetMessageDTO saveMessage(CustomUserDetails principal, SendMessageDTO dto);

    /** F8: a photo message. Same checks as a text message, made before the file is stored. */
    GetMessageDTO sendPhoto(CustomUserDetails principal, Long conversationId, MultipartFile image);

    Page<GetMessageDTO> getChatMessages(CustomUserDetails principal, Long conversationId, Pageable pageable);

    /**
     * V15: the sender changes the text of their own text message. Same rules as sending (match, no block, visible
     * recipient, not banned). 404: no such message, or not in a conversation the caller can reach; 403
     * ACCESS_DENIED: someone else's message; 409: deleted; 400: a photo. The same text changes nothing.
     */
    GetMessageDTO editMessage(CustomUserDetails principal, Long messageId, String content);

    /**
     * V15: the sender deletes their own message (soft delete: text and photo reference cleared, the photo file
     * deleted through the outbox; a reported photo's evidence is a separate copy and stays). Allowed in a
     * read-only conversation. 404 and 403 as for an edit; deleting again changes nothing.
     */
    void deleteMessage(CustomUserDetails principal, Long messageId);
}

package com.datingapp.backend.service;

import com.datingapp.backend.dto.message.ConversationDTO;
import com.datingapp.backend.dto.message.ConversationSummaryDTO;
import com.datingapp.backend.model.Conversation;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

public interface ConversationService {

    ConversationDTO getOrCreateConversation(Long userAId, Long userBId);

    /** 404 (ResourceNotFoundException) for a missing conversation, a non-member and across a block. */
    Conversation getConversationForUser(Long conversationId, Long userId);

    /** F8: the member's reachable conversations, most recently active first, with preview and unread count. */
    Page<ConversationSummaryDTO> listConversations(Long userId, Pageable pageable);

    /** F8: unread messages over all reachable conversations (the same set the list shows). */
    long countUnreadMessages(Long userId);

    /**
     * F8: marks the other member's messages in the conversation as read by this member (also read-only ones).
     * After commit the conversation's topic gets {type:"READ", conversationId, readerId, lastReadMessageId}
     * when anything changed. Same 404 rules as {@link #getConversationForUser}.
     */
    void markRead(Long conversationId, Long readerId);
}

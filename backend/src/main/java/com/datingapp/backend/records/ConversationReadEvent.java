package com.datingapp.backend.records;

/** F8: a member read a conversation up to this message; announced on its topic after commit. */
public record ConversationReadEvent(Long conversationId, Long readerId, Long lastReadMessageId){
}

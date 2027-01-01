package com.datingapp.backend.records;

import java.util.List;

/** Published when an account deletion (Phase 8) or a block (Phase 9) removed these conversations; announced over STOMP after commit (Phase 8). */
public record ConversationsDeletedEvent(List<Long> conversationIds){
}

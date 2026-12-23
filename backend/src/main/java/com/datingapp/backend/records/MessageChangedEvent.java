package com.datingapp.backend.records;

import java.util.Map;

/**
 * V15: a message was edited or deleted. Published in the changing transaction and sent to the conversation's topic
 * after commit ({@code MessageChangeListener}), so the other member's open chat updates at once.
 */
public record MessageChangedEvent(Long conversationId, Map<String, Object> frame){
}

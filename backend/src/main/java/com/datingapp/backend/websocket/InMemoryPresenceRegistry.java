package com.datingapp.backend.websocket;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArraySet;

/** Open chat sessions of this instance (the default; correct with one instance). */
public class InMemoryPresenceRegistry implements WebSocketPresenceRegistry {

    private final ConcurrentHashMap<Long, Set<String>> onlineUsers = new ConcurrentHashMap<>();

    @Override
    public void userConnected(Long userId, String sessionId){
        onlineUsers.computeIfAbsent(userId, k -> new CopyOnWriteArraySet<>()).add(sessionId);
    }

    @Override
    public void userDisconnected(Long userId, String sessionId){
        onlineUsers.computeIfPresent(userId, (id, sessions) -> {
            sessions.remove(sessionId);
            return sessions.isEmpty() ? null : sessions;
        });
    }

    @Override
    public boolean isOnline(Long userId){
        return onlineUsers.containsKey(userId);
    }
}

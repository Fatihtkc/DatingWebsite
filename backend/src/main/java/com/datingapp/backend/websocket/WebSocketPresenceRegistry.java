package com.datingapp.backend.websocket;

/**
 * Which members have an open chat connection (used to decide whether a message also needs a push).
 * <ul>
 *   <li>{@link InMemoryPresenceRegistry} (default): this instance's sessions only.</li>
 *   <li>{@link RedisPresenceRegistry} ({@code app.rate-limit.store=redis}, S7/F8): every instance's sessions, in a
 *       shared Redis, each entry with a lease that its instance renews, so a crashed instance's sessions expire.</li>
 * </ul>
 */
public interface WebSocketPresenceRegistry {

    void userConnected(Long userId, String sessionId);

    void userDisconnected(Long userId, String sessionId);

    boolean isOnline(Long userId);
}

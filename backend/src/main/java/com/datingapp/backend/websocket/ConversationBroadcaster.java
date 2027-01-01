package com.datingapp.backend.websocket;

/**
 * Sends a frame to everyone subscribed to {@code /topic/conversations/{id}} (F8/S7). The STOMP broker is in
 * memory per instance, so with several instances a member connected to another instance would miss it.
 * <ul>
 *   <li>{@link LocalConversationBroadcaster} (default): this instance's broker.</li>
 *   <li>{@link RedisConversationBroadcaster} ({@code app.rate-limit.store=redis}): published on a Redis channel that
 *       every instance (this one included) relays to its own broker.</li>
 * </ul>
 * Per-session frames (a sender's own {@code /user/queue/errors}) stay local: the session is on this instance.
 */
public interface ConversationBroadcaster {

    String TOPIC_PREFIX = "/topic/conversations/";

    void send(Long conversationId, Object payload);
}

package com.datingapp.backend.websocket;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import io.lettuce.core.api.StatefulRedisConnection;
import io.lettuce.core.pubsub.RedisPubSubAdapter;
import io.lettuce.core.pubsub.StatefulRedisPubSubConnection;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.messaging.simp.SimpMessagingTemplate;

/**
 * Conversation frames across instances (F8/S7): {@link #send} publishes {@code {"c": conversationId, "p": payload}}
 * on the Redis channel {@value #CHANNEL}; every instance, this one included, is subscribed and hands the payload
 * to its own STOMP broker, so each subscriber gets the frame exactly once from the instance it is connected to.
 *
 * Failure behaviour: when publishing fails (Redis unreachable), the frame goes to this instance's broker directly,
 * so members on this instance still get it; members on other instances get it on their next reload.
 */
public class RedisConversationBroadcaster implements ConversationBroadcaster, DisposableBean {

    private static final Logger log = LoggerFactory.getLogger(RedisConversationBroadcaster.class);

    static final String CHANNEL = "soulm:conversations";

    private final StatefulRedisConnection<String, String> publisher;
    private final StatefulRedisPubSubConnection<String, String> subscriber;
    private final SimpMessagingTemplate messagingTemplate;
    private final ObjectMapper objectMapper;

    public RedisConversationBroadcaster(StatefulRedisConnection<String, String> publisher, StatefulRedisPubSubConnection<String, String> subscriber,
            SimpMessagingTemplate messagingTemplate, ObjectMapper objectMapper){
        this.publisher = publisher;
        this.subscriber = subscriber;
        this.messagingTemplate = messagingTemplate;
        this.objectMapper = objectMapper;
        subscriber.addListener(new RedisPubSubAdapter<>() {
            @Override
            public void message(String channel, String message){
                if (CHANNEL.equals(channel)){
                    relay(message);
                }
            }
        });
        subscriber.sync().subscribe(CHANNEL);
    }

    @Override
    public void send(Long conversationId, Object payload){
        try{
            String message = objectMapper.writeValueAsString(new Envelope(conversationId, payload));
            publisher.sync().publish(CHANNEL, message);
        } catch (Exception e){
            log.warn("Shared conversation channel unavailable ({}); delivering on this instance only", e.getClass().getSimpleName());
            messagingTemplate.convertAndSend(TOPIC_PREFIX + conversationId, payload);
        }
    }

    void relay(String message){
        try{
            JsonNode envelope = objectMapper.readTree(message);
            long conversationId = envelope.path("c").asLong();
            if (conversationId > 0 && envelope.has("p")){
                messagingTemplate.convertAndSend(TOPIC_PREFIX + conversationId, envelope.get("p"));
            }
        } catch (Exception e){
            log.warn("Unreadable frame on the shared conversation channel ({})", e.getClass().getSimpleName());
        }
    }

    @Override
    public void destroy(){
        try{
            subscriber.sync().unsubscribe(CHANNEL);
        } catch (RuntimeException e){
            // shutting down anyway
        }
    }

    /** What travels on the channel: the conversation and the frame, as JSON. */
    record Envelope(Long c, Object p){
    }
}

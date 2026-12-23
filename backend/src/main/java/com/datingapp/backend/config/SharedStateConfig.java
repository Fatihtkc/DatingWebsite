package com.datingapp.backend.config;

import com.datingapp.backend.security.ratelimit.InMemoryRateLimitStore;
import com.datingapp.backend.security.ratelimit.RateLimitStore;
import com.datingapp.backend.security.ratelimit.RedisRateLimitStore;
import com.datingapp.backend.websocket.ConversationBroadcaster;
import com.datingapp.backend.websocket.InMemoryPresenceRegistry;
import com.datingapp.backend.websocket.LocalConversationBroadcaster;
import com.datingapp.backend.websocket.RedisConversationBroadcaster;
import com.datingapp.backend.websocket.RedisPresenceRegistry;
import com.datingapp.backend.websocket.WebSocketPresenceRegistry;
import com.fasterxml.jackson.databind.ObjectMapper;

import io.github.bucket4j.distributed.ExpirationAfterWriteStrategy;
import io.github.bucket4j.distributed.proxy.ProxyManager;
import io.github.bucket4j.redis.lettuce.Bucket4jLettuce;
import io.lettuce.core.RedisClient;
import io.lettuce.core.RedisURI;
import io.lettuce.core.api.StatefulRedisConnection;
import io.lettuce.core.codec.ByteArrayCodec;
import io.lettuce.core.codec.RedisCodec;
import io.lettuce.core.codec.StringCodec;

import java.time.Clock;
import java.time.Duration;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.messaging.simp.SimpMessagingTemplate;

/**
 * S7: where state that several instances must share lives: rate-limit buckets, chat presence and conversation
 * frames. {@code app.rate-limit.store}:
 * <ul>
 *   <li>{@code memory} (the default; dev, tests, one instance): everything in this process. No Redis client is
 *       created and nothing connects to Redis.</li>
 *   <li>{@code redis}: a shared Redis at {@code app.redis.url} (from {@code REDIS_URL}). Required in prod unless
 *       {@code app.rate-limit.single-instance=true} (ProductionConfigValidator).</li>
 * </ul>
 */
@Configuration
public class SharedStateConfig {

    /** The longest time a bucket may sit unused before Redis drops it (the OTP 24-hour limit needs a day). */
    static final Duration BUCKET_KEEP = Duration.ofHours(25);
    /** A Redis call that takes longer than this counts as "unavailable" (then the in-memory fallback applies). */
    static final Duration REDIS_TIMEOUT = Duration.ofMillis(500);

    // ---------------------------------------------------------------- memory (default)

    // The in-memory RateLimitStore is defined in RateLimitConfig (the web slice tests import that one).

    @Bean
    @ConditionalOnProperty(name = "app.rate-limit.store", havingValue = "memory", matchIfMissing = true)
    WebSocketPresenceRegistry inMemoryPresenceRegistry(){
        return new InMemoryPresenceRegistry();
    }

    @Bean
    @ConditionalOnProperty(name = "app.rate-limit.store", havingValue = "memory", matchIfMissing = true)
    ConversationBroadcaster localConversationBroadcaster(SimpMessagingTemplate messagingTemplate){
        return new LocalConversationBroadcaster(messagingTemplate);
    }

    // ---------------------------------------------------------------- redis

    @Configuration
    @ConditionalOnProperty(name = "app.rate-limit.store", havingValue = "redis")
    static class Redis {

        /** One id per running instance: presence entries name the instance that owns them. */
        private final String instanceId = UUID.randomUUID().toString();

        @Bean(destroyMethod = "shutdown")
        RedisClient redisClient(@Value("${app.redis.url}") String url){
            RedisURI uri = RedisURI.create(url);
            uri.setTimeout(REDIS_TIMEOUT);
            return RedisClient.create(uri);
        }

        @Bean(destroyMethod = "close")
        StatefulRedisConnection<String, byte[]> rateLimitConnection(RedisClient client){
            return client.connect(RedisCodec.of(StringCodec.UTF8, ByteArrayCodec.INSTANCE));
        }

        @Bean(destroyMethod = "close")
        StatefulRedisConnection<String, String> sharedStateConnection(RedisClient client){
            return client.connect();
        }

        @Bean
        RateLimitStore redisRateLimitStore(StatefulRedisConnection<String, byte[]> rateLimitConnection, Clock clock){
            ProxyManager<String> proxyManager = Bucket4jLettuce.casBasedBuilder(rateLimitConnection)
                .expirationAfterWrite(ExpirationAfterWriteStrategy.fixedTimeToLive(BUCKET_KEEP))
                .requestTimeout(REDIS_TIMEOUT)
                .build();
            return new RedisRateLimitStore(proxyManager, new InMemoryRateLimitStore(), clock);
        }

        @Bean
        WebSocketPresenceRegistry redisPresenceRegistry(StatefulRedisConnection<String, String> sharedStateConnection, Clock clock){
            return new RedisPresenceRegistry(sharedStateConnection, instanceId, clock);
        }

        @Bean
        ConversationBroadcaster redisConversationBroadcaster(RedisClient client, StatefulRedisConnection<String, String> sharedStateConnection,
                SimpMessagingTemplate messagingTemplate, ObjectMapper objectMapper){
            return new RedisConversationBroadcaster(sharedStateConnection, client.connectPubSub(), messagingTemplate, objectMapper);
        }
    }
}

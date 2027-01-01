package com.datingapp.backend.websocket;

import io.lettuce.core.Range;
import io.lettuce.core.api.StatefulRedisConnection;
import io.lettuce.core.api.sync.RedisCommands;

import java.time.Clock;
import java.time.Duration;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;

/**
 * Open chat sessions of every instance, in a shared Redis (F8/S7). Per member a sorted set
 * {@code soulm:presence:<userId>} whose members are {@code <instance>:<session>} and whose scores are lease ends
 * (epoch millis). This instance renews the leases of its own sessions every {@link #RENEW_EVERY}; a session of a
 * crashed instance simply runs out after {@link #LEASE}. A member is online when any lease has not ended.
 *
 * Failure behaviour: when Redis cannot be reached, this instance answers from its own sessions (as with one
 * instance), so a message push is at worst sent although the member is connected elsewhere.
 */
public class RedisPresenceRegistry implements WebSocketPresenceRegistry {

    private static final Logger log = LoggerFactory.getLogger(RedisPresenceRegistry.class);

    static final Duration LEASE = Duration.ofSeconds(90);
    static final Duration RENEW_EVERY = Duration.ofSeconds(30);

    private final StatefulRedisConnection<String, String> connection;
    private final String instanceId;
    private final Clock clock;
    private final InMemoryPresenceRegistry local = new InMemoryPresenceRegistry();
    /** This instance's sessions, to renew their leases: session id to member id. */
    private final Map<String, Long> ownSessions = new ConcurrentHashMap<>();

    public RedisPresenceRegistry(StatefulRedisConnection<String, String> connection, String instanceId, Clock clock){
        this.connection = connection;
        this.instanceId = instanceId;
        this.clock = clock;
    }

    @Override
    public void userConnected(Long userId, String sessionId){
        local.userConnected(userId, sessionId);
        ownSessions.put(sessionId, userId);
        try{
            lease(redis(), userId, sessionId);
        } catch (RuntimeException e){
            log.warn("Shared presence unavailable on connect ({})", e.getClass().getSimpleName());
        }
    }

    @Override
    public void userDisconnected(Long userId, String sessionId){
        local.userDisconnected(userId, sessionId);
        ownSessions.remove(sessionId);
        try{
            redis().zrem(key(userId), member(sessionId));
        } catch (RuntimeException e){
            log.warn("Shared presence unavailable on disconnect ({})", e.getClass().getSimpleName());
        }
    }

    @Override
    public boolean isOnline(Long userId){
        try{
            long now = clock.millis();
            return redis().zcount(key(userId), Range.create((double) now, Double.POSITIVE_INFINITY)) > 0;
        } catch (RuntimeException e){
            return local.isOnline(userId);
        }
    }

    /** Renews this instance's leases and drops expired entries of those members. */
    @Scheduled(fixedDelayString = "PT30S")
    public void renewLeases(){
        if (ownSessions.isEmpty()){
            return;
        }
        try{
            RedisCommands<String, String> redis = redis();
            for (Map.Entry<String, Long> session : Set.copyOf(ownSessions.entrySet())){
                lease(redis, session.getValue(), session.getKey());
                redis.zremrangebyscore(key(session.getValue()), Range.create(Double.NEGATIVE_INFINITY, (double) clock.millis()));
            }
        } catch (RuntimeException e){
            log.warn("Shared presence leases not renewed ({})", e.getClass().getSimpleName());
        }
    }

    private void lease(RedisCommands<String, String> redis, Long userId, String sessionId){
        String key = key(userId);
        redis.zadd(key, (double) clock.millis() + LEASE.toMillis(), member(sessionId));
        redis.pexpire(key, LEASE.toMillis() * 2); // the whole set goes when nobody renews it
    }

    private RedisCommands<String, String> redis(){
        return connection.sync();
    }

    private String member(String sessionId){
        return instanceId + ":" + sessionId;
    }

    static String key(Long userId){
        return "soulm:presence:" + userId;
    }
}

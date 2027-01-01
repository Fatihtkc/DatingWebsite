package com.datingapp.backend.config;

import com.datingapp.backend.security.ratelimit.InMemoryRateLimitStore;
import com.datingapp.backend.security.ratelimit.OtpSendRateLimiter;
import com.datingapp.backend.security.ratelimit.RateLimitStore;
import com.datingapp.backend.security.ratelimit.RedisRateLimitStore;
import com.datingapp.backend.websocket.RedisConversationBroadcaster;
import com.datingapp.backend.websocket.RedisPresenceRegistry;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;

import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.BucketConfiguration;
import io.github.bucket4j.distributed.ExpirationAfterWriteStrategy;
import io.github.bucket4j.redis.lettuce.Bucket4jLettuce;
import io.lettuce.core.RedisClient;
import io.lettuce.core.api.StatefulRedisConnection;
import io.lettuce.core.codec.ByteArrayCodec;
import io.lettuce.core.codec.RedisCodec;
import io.lettuce.core.codec.StringCodec;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.web.server.ResponseStatusException;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

/**
 * S7 (and F8 presence) against a real Redis: what several backend instances share. Each "instance" here is its
 * own Redis connection and its own store, registry or broadcaster object, exactly as two processes would have.
 * Limits hold in total under concurrent requests spread over both instances, presence seen by one instance is
 * seen by the other (and runs out when its instance stops renewing), and a conversation frame published on one
 * instance reaches the subscribers of both, once each. Keys hold no address.
 */
@Testcontainers
class DistributedStateIT {

    @Container
    static final GenericContainer<?> REDIS = new GenericContainer<>(DockerImageName.parse("redis:7.4-alpine")).withExposedPorts(6379);

    private static RedisClient client;
    private static final List<AutoCloseable> connections = new ArrayList<>();

    @BeforeAll
    static void connect(){
        client = RedisClient.create("redis://" + REDIS.getHost() + ":" + REDIS.getMappedPort(6379));
    }

    @AfterAll
    static void close() throws Exception {
        for (AutoCloseable connection : connections){
            connection.close();
        }
        client.shutdown();
    }

    /** One backend instance's store (its own connection, its own fallback). */
    private static RateLimitStore instanceStore(){
        StatefulRedisConnection<String, byte[]> connection = client.connect(RedisCodec.of(StringCodec.UTF8, ByteArrayCodec.INSTANCE));
        connections.add(connection);
        return new RedisRateLimitStore(Bucket4jLettuce.casBasedBuilder(connection)
            .expirationAfterWrite(ExpirationAfterWriteStrategy.fixedTimeToLive(Duration.ofHours(25)))
            .build(), new InMemoryRateLimitStore(), Clock.systemUTC());
    }

    private static StatefulRedisConnection<String, String> stringConnection(){
        StatefulRedisConnection<String, String> connection = client.connect();
        connections.add(connection);
        return connection;
    }

    @Test
    void aLimitHoldsInTotalWhenConcurrentRequestsAreSpreadOverTwoInstances() throws Exception {
        RateLimitStore first = instanceStore();
        RateLimitStore second = instanceStore();
        BucketConfiguration twenty = BucketConfiguration.builder()
            .addLimit(Bandwidth.builder().capacity(20).refillIntervally(20, Duration.ofHours(1)).build()).build();
        String key = "http:login:203.0.113." + UUID.randomUUID().toString().substring(0, 4);

        ExecutorService pool = Executors.newFixedThreadPool(16);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Boolean>> results = new ArrayList<>();
        for (int i = 0; i < 100; i++){
            RateLimitStore instance = i % 2 == 0 ? first : second;
            Callable<Boolean> request = () -> {
                start.await();
                return instance.tryConsume(key, twenty);
            };
            results.add(pool.submit(request));
        }
        start.countDown();
        long allowed = 0;
        for (Future<Boolean> result : results){
            if (result.get()){
                allowed++;
            }
        }
        pool.shutdown();

        assertThat(allowed).as("20 in total, not 20 per instance").isEqualTo(20);
    }

    @Test
    void theOtpLimitsAreSharedAndRedisHoldsNoAddress(){
        OtpSendRateLimiter onFirst = new OtpSendRateLimiter(instanceStore());
        OtpSendRateLimiter onSecond = new OtpSendRateLimiter(instanceStore());
        String address = "s7-" + UUID.randomUUID() + "@example.test";

        onFirst.checkAndRecord(address);
        assertThatThrownBy(() -> onSecond.checkAndRecord(address))
            .as("the 60-second cooldown is seen by the other instance")
            .isInstanceOf(ResponseStatusException.class);

        List<String> keys = stringConnection().sync().keys("soulm:rl:*");
        assertThat(keys).isNotEmpty().noneMatch(key -> key.contains("@") || key.contains("example"));
    }

    @Test
    void presenceIsSeenByEveryInstanceAndRunsOutWhenItsInstanceStops(){
        AtomicReference<Instant> now = new AtomicReference<>(Instant.parse("2026-11-27T10:00:00Z"));
        Clock clock = new Clock(){
            @Override public ZoneOffset getZone(){ return ZoneOffset.UTC; }
            @Override public Clock withZone(java.time.ZoneId zone){ return this; }
            @Override public Instant instant(){ return now.get(); }
        };
        RedisPresenceRegistry first = new RedisPresenceRegistry(stringConnection(), "instance-a", clock);
        RedisPresenceRegistry second = new RedisPresenceRegistry(stringConnection(), "instance-b", clock);
        long member = 9_000_000L + (long) (Math.random() * 1000);

        assertThat(second.isOnline(member)).isFalse();
        first.userConnected(member, "session-1");
        assertThat(second.isOnline(member)).as("connected on the other instance").isTrue();

        first.userDisconnected(member, "session-1");
        assertThat(second.isOnline(member)).isFalse();

        // A session whose instance crashed: nobody renews its lease, so it runs out.
        first.userConnected(member, "session-2");
        now.set(now.get().plusSeconds(60));
        first.renewLeases(); // still alive: renewed
        now.set(now.get().plusSeconds(80));
        assertThat(second.isOnline(member)).as("renewed 80 s ago, lease 90 s").isTrue();
        now.set(now.get().plusSeconds(20));
        assertThat(second.isOnline(member)).as("not renewed for 100 s: gone").isFalse();
    }

    @Test
    void aConversationFrameReachesTheSubscribersOfEveryInstanceOnce(){
        ObjectMapper json = new ObjectMapper().registerModule(new JavaTimeModule());
        SimpMessagingTemplate brokerA = mock(SimpMessagingTemplate.class);
        SimpMessagingTemplate brokerB = mock(SimpMessagingTemplate.class);
        RedisConversationBroadcaster first = new RedisConversationBroadcaster(stringConnection(), client.connectPubSub(), brokerA, json);
        new RedisConversationBroadcaster(stringConnection(), client.connectPubSub(), brokerB, json);

        first.send(77L, Map.of("type", "READ", "conversationId", 77, "readerId", 5, "lastReadMessageId", 40));

        for (SimpMessagingTemplate broker : List.of(brokerA, brokerB)){
            verify(broker, timeout(5000).times(1)).convertAndSend(eq("/topic/conversations/77"),
                argThat((Object payload) -> payload instanceof JsonNode node && "READ".equals(node.path("type").asText())
                    && node.path("lastReadMessageId").asLong() == 40));
        }
    }
}

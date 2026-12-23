package com.datingapp.backend.config;

import com.datingapp.backend.security.ratelimit.RateLimitStore;
import com.datingapp.backend.security.ratelimit.RedisRateLimitStore;
import com.datingapp.backend.support.MySqlTestcontainersConfig;
import com.datingapp.backend.websocket.ConversationBroadcaster;
import com.datingapp.backend.websocket.RedisConversationBroadcaster;
import com.datingapp.backend.websocket.RedisPresenceRegistry;
import com.datingapp.backend.websocket.WebSocketPresenceRegistry;

import io.lettuce.core.RedisClient;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/**
 * S7: the whole application with app.rate-limit.store=redis. Rate limits, presence and conversation frames use
 * the shared implementations, and a real rate-limited endpoint (check-user, 20 per minute per IP) is counted in
 * Redis under a hashed key.
 */
@Testcontainers
@SpringBootTest(properties = "app.rate-limit.store=redis")
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(MySqlTestcontainersConfig.class)
class RedisSharedStateIT {

    @Container
    static final GenericContainer<?> REDIS = new GenericContainer<>(DockerImageName.parse("redis:7.4-alpine")).withExposedPorts(6379);

    @DynamicPropertySource
    static void redis(DynamicPropertyRegistry registry){
        registry.add("app.redis.url", () -> "redis://" + REDIS.getHost() + ":" + REDIS.getMappedPort(6379));
    }

    @Autowired private RateLimitStore rateLimitStore;
    @Autowired private WebSocketPresenceRegistry presenceRegistry;
    @Autowired private ConversationBroadcaster broadcaster;
    @Autowired private RedisClient redisClient;
    @Autowired private MockMvc mockMvc;

    @Test
    void theSharedImplementationsAreWiredIn(){
        assertThat(rateLimitStore).isInstanceOf(RedisRateLimitStore.class);
        assertThat(presenceRegistry).isInstanceOf(RedisPresenceRegistry.class);
        assertThat(broadcaster).isInstanceOf(RedisConversationBroadcaster.class);
    }

    @Test
    void anEndpointIsLimitedThroughRedis() throws Exception {
        List<Integer> statuses = new ArrayList<>();
        for (int i = 0; i < 21; i++){
            statuses.add(mockMvc.perform(post("/api/users/check-user").contentType("application/json")
                .content("{\"email\":\"s7-" + i + "@example.test\",\"username\":\"s7_user_" + i + "\"}")
                .with(request -> { request.setRemoteAddr("198.51.100.77"); return request; })).andReturn().getResponse().getStatus());
        }

        assertThat(statuses.subList(0, 20)).doesNotContain(429);
        assertThat(statuses.get(20)).isEqualTo(429);
        try (var connection = redisClient.connect()){
            assertThat(connection.sync().exists(hashedKey("http:check-user:198.51.100.77")))
                .as("the bucket is in Redis under its hashed name").isEqualTo(1L);
            assertThat(connection.sync().keys("*198.51.100.77*")).as("no IP in any key").isEmpty();
        }
    }

    private static String hashedKey(String key){
        try{
            var method = RedisRateLimitStore.class.getDeclaredMethod("redisKey", String.class);
            method.setAccessible(true);
            return (String) method.invoke(null, key);
        } catch (ReflectiveOperationException e){
            throw new IllegalStateException(e);
        }
    }
}

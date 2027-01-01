package com.datingapp.backend.websocket;

import com.datingapp.backend.security.ratelimit.RateLimitStore;

import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.BucketConfiguration;

import java.time.Duration;

import org.springframework.stereotype.Component;

/** Chat messages: at most 20 per 10 seconds per member, counted in the shared {@link RateLimitStore} (S7). */
@Component
public class WebSocketRateLimiter{

    private static final int MAX_MESSAGES = 20;
    private static final Duration WINDOW = Duration.ofSeconds(10);

    private static final BucketConfiguration LIMIT = BucketConfiguration.builder()
        .addLimit(Bandwidth.builder().capacity(MAX_MESSAGES).refillIntervally(MAX_MESSAGES, WINDOW).build())
        .build();

    private final RateLimitStore store;

    public WebSocketRateLimiter(RateLimitStore store){
        this.store = store;
    }

    public boolean isAllowed(Long userId){
        return store.tryConsume("chat-send:" + userId, LIMIT);
    }
}

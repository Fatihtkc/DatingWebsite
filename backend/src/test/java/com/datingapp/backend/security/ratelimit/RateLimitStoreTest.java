package com.datingapp.backend.security.ratelimit;

import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.BucketConfiguration;
import io.github.bucket4j.distributed.proxy.ProxyManager;

import java.time.Clock;
import java.time.Duration;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** S7 without Docker: the in-memory store, the Redis store's key hashing and its fallback when Redis is down. */
class RateLimitStoreTest {

    private static final BucketConfiguration THREE = BucketConfiguration.builder()
        .addLimit(Bandwidth.builder().capacity(3).refillIntervally(3, Duration.ofHours(1)).build()).build();

    @Test
    void theInMemoryStoreCountsPerKey(){
        InMemoryRateLimitStore store = new InMemoryRateLimitStore();

        assertThat(store.tryConsume("a", THREE)).isTrue();
        assertThat(store.tryConsume("a", THREE)).isTrue();
        assertThat(store.tryConsume("a", THREE)).isTrue();
        assertThat(store.tryConsume("a", THREE)).isFalse();
        assertThat(store.tryConsume("b", THREE)).as("another key").isTrue();
    }

    @Test
    @SuppressWarnings("unchecked")
    void whenRedisIsDownTheInstanceStillLimitsWithItsOwnBuckets(){
        ProxyManager<String> broken = mock(ProxyManager.class);
        when(broken.getProxy(anyString(), any())).thenThrow(new IllegalStateException("connection refused"));
        RedisRateLimitStore store = new RedisRateLimitStore(broken, new InMemoryRateLimitStore(), Clock.systemUTC());

        assertThat(store.tryConsume("login:1.2.3.4", THREE)).isTrue();
        assertThat(store.tryConsume("login:1.2.3.4", THREE)).isTrue();
        assertThat(store.tryConsume("login:1.2.3.4", THREE)).isTrue();
        assertThat(store.tryConsume("login:1.2.3.4", THREE)).as("never 'no limit'").isFalse();
    }

    @Test
    void redisKeysAreHashedSoNoAddressIsStored(){
        String key = RedisRateLimitStore.redisKey("otp-send:ann@example.test");

        assertThat(key).startsWith("soulm:rl:").hasSize("soulm:rl:".length() + 64).doesNotContain("@").doesNotContain("ann");
        assertThat(RedisRateLimitStore.redisKey("otp-send:ann@example.test")).as("stable").isEqualTo(key);
    }
}

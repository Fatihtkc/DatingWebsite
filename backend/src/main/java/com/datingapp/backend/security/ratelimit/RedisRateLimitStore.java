package com.datingapp.backend.security.ratelimit;

import io.github.bucket4j.BucketConfiguration;
import io.github.bucket4j.distributed.proxy.ProxyManager;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.concurrent.atomic.AtomicReference;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Buckets in a shared Redis (S7), through Bucket4j's compare-and-swap proxy, so a limit holds across every
 * instance. Keys are {@code soulm:rl:<sha-256 of the bucket name>}: no e-mail address or IP is stored in Redis.
 *
 * Failure behaviour: when Redis cannot be reached (or answers too slowly), the request is limited by this
 * instance's own in-memory bucket for the same key, and a warning is logged at most once a minute. The limit
 * stays (per instance) and the site stays up; it is never "no limit" and never "refuse everything".
 */
public class RedisRateLimitStore implements RateLimitStore {

    private static final Logger log = LoggerFactory.getLogger(RedisRateLimitStore.class);
    private static final Duration WARN_EVERY = Duration.ofMinutes(1);

    private final ProxyManager<String> proxyManager;
    private final RateLimitStore fallback;
    private final Clock clock;
    private final AtomicReference<Instant> lastWarning = new AtomicReference<>(Instant.EPOCH);

    public RedisRateLimitStore(ProxyManager<String> proxyManager, RateLimitStore fallback, Clock clock){
        this.proxyManager = proxyManager;
        this.fallback = fallback;
        this.clock = clock;
    }

    @Override
    public boolean tryConsume(String key, BucketConfiguration configuration){
        try{
            return proxyManager.getProxy(redisKey(key), () -> configuration).tryConsume(1);
        } catch (RuntimeException e){
            warn(e);
            return fallback.tryConsume(key, configuration);
        }
    }

    static String redisKey(String key){
        try{
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(key.getBytes(StandardCharsets.UTF_8));
            return "soulm:rl:" + HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e){
            throw new IllegalStateException(e);
        }
    }

    private void warn(RuntimeException e){
        Instant now = clock.instant();
        Instant last = lastWarning.get();
        if (now.isAfter(last.plus(WARN_EVERY)) && lastWarning.compareAndSet(last, now)){
            // The exception type only: a message could quote the key (which is a hash anyway) or the address.
            log.warn("Shared rate-limit store unavailable ({}); limiting per instance until it is back", e.getClass().getSimpleName());
        }
    }
}

package com.datingapp.backend.security.ratelimit;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;

import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.Bucket;
import io.github.bucket4j.BucketConfiguration;
import io.github.bucket4j.local.LocalBucketBuilder;

import java.time.Duration;

/**
 * Buckets in this process (S7: the default, and the fallback of {@link RedisRateLimitStore}). A bucket is kept
 * while it is used and for a day after (the longest window, OTP's 24 hours, needs that), at most 200 000.
 */
public class InMemoryRateLimitStore implements RateLimitStore {

    private final Cache<String, Bucket> buckets = Caffeine.newBuilder()
        .maximumSize(200_000)
        .expireAfterAccess(Duration.ofHours(25))
        .build();

    @Override
    public boolean tryConsume(String key, BucketConfiguration configuration){
        return buckets.get(key, k -> local(configuration)).tryConsume(1);
    }

    private static Bucket local(BucketConfiguration configuration){
        LocalBucketBuilder builder = Bucket.builder();
        for (Bandwidth bandwidth : configuration.getBandwidths()){
            builder.addLimit(bandwidth);
        }
        return builder.build();
    }
}

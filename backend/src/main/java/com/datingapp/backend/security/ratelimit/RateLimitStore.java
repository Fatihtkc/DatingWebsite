package com.datingapp.backend.security.ratelimit;

import io.github.bucket4j.BucketConfiguration;

/**
 * Where rate-limit buckets live (S7). Every limiter of the application goes through this: the HTTP rules
 * ({@link RateLimitFilter}), the OTP send limits, password-reset requests and chat messages.
 * <ul>
 *   <li>{@code app.rate-limit.store=memory} (default; dev, tests, one instance): buckets in this process.</li>
 *   <li>{@code app.rate-limit.store=redis}: buckets in a shared Redis, so every instance counts the same requests.
 *       Keys are hashed (no e-mail address or IP in Redis); when Redis cannot be reached the instance falls back to
 *       its own in-memory buckets (still limited, per instance) and logs a warning, instead of failing open or
 *       refusing everything.</li>
 * </ul>
 */
public interface RateLimitStore {

    /**
     * Takes one token from the bucket named {@code key}, creating it with {@code configuration} if it does not
     * exist yet. True when the request may go ahead. The same key must always come with the same configuration.
     */
    boolean tryConsume(String key, BucketConfiguration configuration);
}

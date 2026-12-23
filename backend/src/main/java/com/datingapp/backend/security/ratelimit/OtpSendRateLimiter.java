package com.datingapp.backend.security.ratelimit;

import com.datingapp.backend.security.EmailNormalizer;

import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.BucketConfiguration;

import java.time.Duration;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

/**
 * Verification codes (signup OTP): per address one every 60 seconds, 3 per 10 minutes and 10 per 24 hours, and
 * at most 30 per minute in total. Counted in the shared {@link RateLimitStore} (S7), so the limits hold across
 * instances (they used to be per instance). Over a limit: 429 TOO_MANY_REQUESTS.
 */
@Component
public class OtpSendRateLimiter{

    static final BucketConfiguration PER_ADDRESS = BucketConfiguration.builder()
        .addLimit(Bandwidth.builder().capacity(1).refillIntervally(1, Duration.ofSeconds(60)).build())
        .addLimit(Bandwidth.builder().capacity(3).refillGreedy(3, Duration.ofMinutes(10)).build())
        .addLimit(Bandwidth.builder().capacity(10).refillGreedy(10, Duration.ofHours(24)).build())
        .build();

    static final BucketConfiguration GLOBAL = BucketConfiguration.builder()
        .addLimit(Bandwidth.builder().capacity(30).refillGreedy(30, Duration.ofMinutes(1)).build())
        .build();

    private final RateLimitStore store;

    public OtpSendRateLimiter(RateLimitStore store){
        this.store = store;
    }

    public void checkAndRecord(String email){

        String normalizedEmail = EmailNormalizer.normalize(email);

        // The address first: a refused address must not use up the global allowance.
        if (!store.tryConsume("otp-send:" + normalizedEmail, PER_ADDRESS) || !store.tryConsume("otp-send:global", GLOBAL)){
            throw tooManyRequests();
        }
    }

    private ResponseStatusException tooManyRequests(){
        return new ResponseStatusException(
                HttpStatus.TOO_MANY_REQUESTS,
                "Please wait before requesting another verification code."
        );
    }
}

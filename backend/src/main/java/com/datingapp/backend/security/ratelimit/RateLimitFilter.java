package com.datingapp.backend.security.ratelimit;

import com.datingapp.backend.monitoring.AppMetrics;
import com.datingapp.backend.security.EmailNormalizer;

import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.BucketConfiguration;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;
import java.util.List;

import lombok.RequiredArgsConstructor;

import org.springframework.lang.NonNull;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * The HTTP rate-limit rules (RateLimitConfig): the first matching rule wins. Buckets live in the
 * {@link RateLimitStore} (S7: in this process, or shared by every instance through Redis).
 */
@Component
@RequiredArgsConstructor
public class RateLimitFilter extends OncePerRequestFilter{

    private final List<RateLimitRule> rules;
    private final RateLimitStore store;

    @Override
    protected void doFilterInternal(@NonNull HttpServletRequest request, @NonNull HttpServletResponse response,
                @NonNull FilterChain filterChain) throws ServletException, IOException{

        for (RateLimitRule rule : rules){
            if (rule.matcher().test(request)){
                String bucketKey = "http:" + rule.name() + ":" + resolveKey(request, rule.keyStrategy());

                if (!store.tryConsume(bucketKey, configuration(rule))){
                    AppMetrics.rateLimited(rule.name());
                    response.setStatus(429);
                    response.setContentType("application/json");
                    response.getWriter().write(
                        "{\"error\":\"Too many requests. Please try again later.\"}"
                    );
                    return;
                }

                break;
            }
        }

        filterChain.doFilter(request, response);
    }

    static BucketConfiguration configuration(RateLimitRule rule){
        return BucketConfiguration.builder()
            .addLimit(Bandwidth.builder().capacity(rule.capacity()).refillGreedy(rule.capacity(), rule.window()).build())
            .build();
    }

    private String resolveKey(HttpServletRequest request, RateLimitRule.KeyStrategy strategy){

        switch (strategy){

            case USER:
                Authentication auth = SecurityContextHolder.getContext().getAuthentication();

                if (auth != null && auth.isAuthenticated() && !"anonymousUser".equals(auth.getPrincipal())){
                    return auth.getName();
                }

                return resolveIp(request);

            case EMAIL:
                // Only a query parameter can be read here (a body would be consumed). No rule uses this since S9
                // moved every e-mail into request bodies; the per-address limits live in the services instead.
                String email = request.getParameter("email");

                if (email != null && !email.isBlank()){
                    return EmailNormalizer.normalize(email);
                }

                return resolveIp(request);

            case IP:
            default:
                return resolveIp(request);
        }
    }

    private String resolveIp(HttpServletRequest request){
        return request.getRemoteAddr();
    }
}

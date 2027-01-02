package com.datingapp.backend.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import com.datingapp.backend.security.ratelimit.RateLimitRule;

import java.time.Duration;
import java.util.List;

@Configuration
public class RateLimitConfig {

    /** DELETE /api/users/{id} */
    static final java.util.regex.Pattern ACCOUNT_PATH = java.util.regex.Pattern.compile("^/api/users/\\d+$");

    /** POST /api/likes/users/{likedId}/like */
    static final java.util.regex.Pattern LIKE_PATH = java.util.regex.Pattern.compile("^/api/likes/users/\\d+/like$");

    /** POST and DELETE /api/discover/{userId}/pass (V18) */
    static final java.util.regex.Pattern PASS_PATH = java.util.regex.Pattern.compile("^/api/discover/\\d+/pass$");

    /** POST /api/conversations/{conversationId}/images (F8) */
    static final java.util.regex.Pattern CHAT_PHOTO_PATH = java.util.regex.Pattern.compile("^/api/conversations/\\d+/images$");

    /** PUT and DELETE /api/messages/{messageId} (V15) */
    static final java.util.regex.Pattern MESSAGE_PATH = java.util.regex.Pattern.compile("^/api/messages/\\d+$");

    /** S7: buckets in this process unless app.rate-limit.store=redis (SharedStateConfig then provides the shared one). */
    @Bean
    @org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(name = "app.rate-limit.store", havingValue = "memory", matchIfMissing = true)
    public com.datingapp.backend.security.ratelimit.RateLimitStore inMemoryRateLimitStore(){
        return new com.datingapp.backend.security.ratelimit.InMemoryRateLimitStore();
    }

    @Bean
    public List<RateLimitRule> rateLimitRules(){
        return List.of(
            new RateLimitRule(
                "login",
                req -> req.getRequestURI().equals("/api/auth/login") && "POST".equalsIgnoreCase(req.getMethod()),
                5, Duration.ofMinutes(1),
                RateLimitRule.KeyStrategy.IP
            ),

            new RateLimitRule(
                "ban-appeal",
                req -> req.getRequestURI().equals("/api/auth/appeal"),
                5, Duration.ofMinutes(15),
                RateLimitRule.KeyStrategy.IP
            ),

            new RateLimitRule(
                // The password is checked, and every export reads all the member's rows and photos.
                "data-export",
                req -> req.getRequestURI().equals("/api/users/me/export"),
                5, Duration.ofHours(1),
                RateLimitRule.KeyStrategy.USER
            ),

            new RateLimitRule(
                // Codes of an open login; each challenge also takes five at most, each account ten in 15 minutes.
                "login-verify",
                req -> req.getRequestURI().equals("/api/auth/login/verify") || req.getRequestURI().equals("/api/auth/login/setup"),
                15, Duration.ofMinutes(1),
                RateLimitRule.KeyStrategy.IP
            ),

            new RateLimitRule(
                "two-factor",
                req -> "POST".equalsIgnoreCase(req.getMethod()) && req.getRequestURI().startsWith("/api/two-factor/"),
                15, Duration.ofMinutes(15),
                RateLimitRule.KeyStrategy.USER
            ),

            new RateLimitRule(
                "signup",
                req -> req.getRequestURI().equals("/api/users/signup") && "POST".equalsIgnoreCase(req.getMethod()),
                3, Duration.ofMinutes(10),
                RateLimitRule.KeyStrategy.IP
            ),

            new RateLimitRule(
                // Any method on the path: the old GET form (400 since S9, 2026-12-22) is counted too.
                "check-user",
                req -> req.getRequestURI().equals("/api/users/check-user"),
                20, Duration.ofMinutes(1),
                RateLimitRule.KeyStrategy.IP
            ),

            new RateLimitRule(
                // The real path (LikeController). Until Phase 6b this rule matched "POST /api/likes", which no
                // endpoint serves, so likes were never limited (root issue S7). RateLimitRulePathsIT keeps every
                // rule tied to a real controller mapping.
                "likes",
                req -> "POST".equalsIgnoreCase(req.getMethod()) && LIKE_PATH.matcher(req.getRequestURI()).matches(),
                30, Duration.ofMinutes(1),
                RateLimitRule.KeyStrategy.USER
            ),

            new RateLimitRule(
                "matches",
                req -> req.getRequestURI().equals("/api/matches") && "POST".equalsIgnoreCase(req.getMethod()),
                20, Duration.ofMinutes(1),
                RateLimitRule.KeyStrategy.USER
            ),

            new RateLimitRule(
                "image-upload",
                // The real upload path only (Phase 7). This rule used to match any POST/PUT containing "/images",
                // so moderators approving or rejecting photos hit the upload limit too.
                req -> "POST".equalsIgnoreCase(req.getMethod()) && req.getRequestURI().equals("/api/users/me/images"),
                10, Duration.ofMinutes(5),
                RateLimitRule.KeyStrategy.USER
            ),

            new RateLimitRule(
                "send-verification",
                request -> request.getRequestURI().equals("/api/auth/send-verification"),
                5,
                Duration.ofMinutes(10),
                RateLimitRule.KeyStrategy.IP
            ),

            new RateLimitRule(
                "forgot-password",
                request -> request.getRequestURI().equals("/api/auth/forgot-password"),
                5,
                Duration.ofMinutes(15),
                RateLimitRule.KeyStrategy.IP
            ),

            new RateLimitRule(
                "verify",
                request -> request.getMethod().equals("POST") && request.getRequestURI().equals("/api/auth/verify"),
                5,
                Duration.ofMinutes(10),
                RateLimitRule.KeyStrategy.IP
            ),

            new RateLimitRule(
                "reset-password",
                request -> request.getMethod().equals("POST") && request.getRequestURI().equals("/api/auth/reset-password"),
                5,
                Duration.ofMinutes(15),
                RateLimitRule.KeyStrategy.IP
            ),

            new RateLimitRule(
                "complaint",
                request -> request.getMethod().equals("POST") && request.getRequestURI().equals("/api/complaints"),
                5,
                Duration.ofHours(1),
                RateLimitRule.KeyStrategy.USER
            ),

            new RateLimitRule(
                // V14: each report copies a photo to disk.
                "chat-photo-report",
                request -> request.getMethod().equals("POST") && request.getRequestURI().equals("/api/complaints/chat-photo"),
                10,
                Duration.ofHours(1),
                RateLimitRule.KeyStrategy.USER
            ),

            new RateLimitRule(
                "profile-lookup",
                request -> request.getMethod().equals("GET") && request.getRequestURI().matches("/api/users/\\d+"),
                120,
                Duration.ofMinutes(1),
                RateLimitRule.KeyStrategy.USER
            ),

            new RateLimitRule(
                // Phase 8: account deletion needs the current password: limit guessing it here too.
                "account-delete",
                request -> request.getMethod().equals("DELETE") && ACCOUNT_PATH.matcher(request.getRequestURI()).matches(),
                5,
                Duration.ofMinutes(15),
                RateLimitRule.KeyStrategy.USER
            ),

            new RateLimitRule(
                // Password changes need the current password: limit guessing it through these endpoints.
                "password-change",
                request -> request.getMethod().equals("PUT") && (
                    request.getRequestURI().equals("/api/users/me/password")
                    || request.getRequestURI().equals("/api/admin/me/password")),
                5,
                Duration.ofMinutes(15),
                RateLimitRule.KeyStrategy.USER
            ),

            new RateLimitRule(
                // Moving one's own location repeatedly is the remaining way to triangulate someone.
                "location-update",
                request -> request.getMethod().equals("PUT") && request.getRequestURI().equals("/api/users/me/location"),
                10,
                Duration.ofHours(1),
                RateLimitRule.KeyStrategy.USER
            ),

            new RateLimitRule(
                // F8: every chat photo is re-encoded and checked by Rekognition (cost and CPU).
                // V15: editing and deleting one's own messages (GET on the same path, the history, is not limited).
                "message-change",
                request -> (request.getMethod().equals("PUT") || request.getMethod().equals("DELETE")) && MESSAGE_PATH.matcher(request.getRequestURI()).matches(),
                30,
                Duration.ofMinutes(1),
                RateLimitRule.KeyStrategy.USER
            ),

            new RateLimitRule(
                "chat-photo",
                request -> request.getMethod().equals("POST") && CHAT_PHOTO_PATH.matcher(request.getRequestURI()).matches(),
                20,
                Duration.ofMinutes(10),
                RateLimitRule.KeyStrategy.USER
            ),

            new RateLimitRule(
                // V13: every challenge is a push to a device; a stolen token must not become a way to spam its owner.
                "push-challenge",
                request -> request.getMethod().equals("POST") && request.getRequestURI().equals("/api/notifications/fcm-token/challenge"),
                5,
                Duration.ofMinutes(10),
                RateLimitRule.KeyStrategy.USER
            ),

            new RateLimitRule(
                "verification",
                request -> request.getMethod().equals("POST") && request.getRequestURI().startsWith("/api/users/me/verification"),
                10,
                Duration.ofHours(1),
                RateLimitRule.KeyStrategy.USER
            ),

            new RateLimitRule(
                "discover",
                request -> request.getMethod().equals("GET") && request.getRequestURI().equals("/api/discover"),
                30,
                Duration.ofMinutes(1),
                RateLimitRule.KeyStrategy.USER
            ),

            new RateLimitRule(
                "pass",
                request -> PASS_PATH.matcher(request.getRequestURI()).matches(),
                60,
                Duration.ofMinutes(1),
                RateLimitRule.KeyStrategy.USER
            )

        );
    }
}
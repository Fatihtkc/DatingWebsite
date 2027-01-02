package com.datingapp.backend.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Phase 10: stops a "prod" start whose deployment settings are unsafe. Values come from environment variables
 * (application-prod.properties); a missing one already fails placeholder resolution, this check covers values
 * that are set but wrong. Messages name the property and the rule, never the value.
 */
@Component
@Profile("prod")
public class ProductionConfigValidator {

    public ProductionConfigValidator(
            @Value("${app.cors.allowed-origins}") String corsOrigin,
            @Value("${app.frontend-url}") String frontendUrl,
            @Value("${app.require-ssl:false}") boolean requireSsl,
            @Value("${spring.jpa.show-sql:false}") boolean showSql,
            @Value("${server.tomcat.remoteip.internal-proxies:}") String trustedProxies,
            @Value("${app.rate-limit.store:memory}") String rateLimitStore,
            @Value("${app.redis.url:}") String redisUrl,
            @Value("${app.rate-limit.single-instance:false}") boolean singleInstance,
            @Value("${app.redis.private-network:false}") boolean redisOnPrivateNetwork,
            @Value("${app.seed.enabled:false}") boolean seedEnabled){

        List<String> problems = validate(corsOrigin, frontendUrl, requireSsl, showSql, trustedProxies);
        problems.addAll(validateSharedState(rateLimitStore, redisUrl, singleInstance, redisOnPrivateNetwork));
        problems.addAll(validateSeed(seedEnabled));
        if (!problems.isEmpty()){
            throw new IllegalStateException("Unsafe production configuration: " + String.join("; ", problems)
                + ". See application-prod.properties.example.");
        }
    }

    /** The synthetic data seed (seed package) is for throwaway local databases; it never runs in production. */
    static List<String> validateSeed(boolean seedEnabled){
        return seedEnabled ? List.of("app.seed.enabled must be false: the synthetic data seed never runs in production") : List.of();
    }

    static List<String> validate(String corsOrigin, String frontendUrl, boolean requireSsl, boolean showSql, String trustedProxies){
        List<String> problems = new ArrayList<>();

        if (!isPublicHttps(corsOrigin) || corsOrigin.contains(",") || corsOrigin.contains("*")){
            problems.add("app.cors.allowed-origins (CORS_ALLOWED_ORIGIN) must be one https origin that is not localhost");
        }
        if (!isPublicHttps(frontendUrl)){
            problems.add("app.frontend-url (FRONTEND_URL) must be an https URL that is not localhost");
        }
        if (!requireSsl){
            problems.add("app.require-ssl must be true");
        }
        if (showSql){
            problems.add("spring.jpa.show-sql must be false");
        }
        if (trustedProxies == null || trustedProxies.isBlank() || trustedProxies.trim().equals(".*")){
            problems.add("server.tomcat.remoteip.internal-proxies (TRUSTED_PROXIES) must name the reverse proxies, not be empty or match everything");
        }
        return problems;
    }

    /**
     * S7: several instances must share rate limits, chat presence and conversation frames through Redis. So prod
     * needs either a TLS Redis URL (rediss://, REDIS_URL) or the explicit statement that only one instance runs
     * (RATE_LIMIT_SINGLE_INSTANCE=true with RATE_LIMIT_STORE=memory): never per-instance limits by accident.
     */
    static List<String> validateSharedState(String store, String redisUrl, boolean singleInstance){
        return validateSharedState(store, redisUrl, singleInstance, false);
    }

    /**
     * @param redisOnPrivateNetwork REDIS_PRIVATE_NETWORK: Redis runs on this host's own container network (deploy/),
     *     where nothing leaves the machine, so a redis:// URL without TLS is accepted
     */
    static List<String> validateSharedState(String store, String redisUrl, boolean singleInstance, boolean redisOnPrivateNetwork){
        List<String> problems = new ArrayList<>();
        String chosen = store == null ? "" : store.trim().toLowerCase(Locale.ROOT);
        switch (chosen){
            case "redis" -> {
                if (!isRedis(redisUrl, redisOnPrivateNetwork)){
                    problems.add("app.redis.url (REDIS_URL) must be a rediss:// URL (TLS) with a host when app.rate-limit.store is redis");
                }
            }
            case "memory" -> {
                if (!singleInstance){
                    problems.add("app.rate-limit.store (RATE_LIMIT_STORE) is memory: limits would be per instance; use redis, "
                        + "or set app.rate-limit.single-instance (RATE_LIMIT_SINGLE_INSTANCE) to true when exactly one instance runs");
                }
            }
            default -> problems.add("app.rate-limit.store (RATE_LIMIT_STORE) must be redis or memory");
        }
        return problems;
    }

    private static boolean isRedis(String value, boolean plainAllowed){
        if (value == null || value.isBlank()){
            return false;
        }
        try{
            URI uri = URI.create(value.trim());
            return ("rediss".equalsIgnoreCase(uri.getScheme()) || (plainAllowed && "redis".equalsIgnoreCase(uri.getScheme()))) && uri.getHost() != null && !uri.getHost().isBlank();
        } catch (IllegalArgumentException e){
            return false;
        }
    }

    private static boolean isPublicHttps(String value){
        if (value == null || value.isBlank()){
            return false;
        }
        try{
            URI uri = URI.create(value.trim());
            String host = uri.getHost();
            if (!"https".equalsIgnoreCase(uri.getScheme()) || host == null){
                return false;
            }
            String lower = host.toLowerCase(Locale.ROOT);
            return !lower.equals("localhost") && !lower.endsWith(".localhost") && !lower.equals("127.0.0.1") && !lower.equals("[::1]");
        } catch (IllegalArgumentException e){
            return false;
        }
    }
}

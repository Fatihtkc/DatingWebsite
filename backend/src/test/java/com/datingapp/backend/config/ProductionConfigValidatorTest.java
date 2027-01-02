package com.datingapp.backend.config;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.assertj.core.api.Assertions.assertThat;

/** Phase 10: a "prod" start refuses unsafe deployment settings; other profiles are not affected. */
class ProductionConfigValidatorTest {

    @Test
    void theSyntheticSeedIsRefusedInProduction(){
        assertThat(ProductionConfigValidator.validateSeed(true)).singleElement().asString().contains("app.seed.enabled");
        assertThat(ProductionConfigValidator.validateSeed(false)).isEmpty();
    }

    private static final String[] SAFE = {
        "app.cors.allowed-origins=https://app.example.test",
        "app.frontend-url=https://app.example.test",
        "app.require-ssl=true",
        "spring.jpa.show-sql=false",
        "server.tomcat.remoteip.internal-proxies=10\\.0\\.0\\.5",
        // S7: shared state through a TLS Redis (or an explicit single instance, see below).
        "app.rate-limit.store=redis",
        "app.redis.url=rediss://:not-a-real-password@redis.example.test:6380/0"
    };

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
        .withUserConfiguration(ProductionConfigValidator.class);

    @Test
    void aSafeProductionConfigurationStarts(){
        runner.withPropertyValues(SAFE).withPropertyValues("spring.profiles.active=prod")
            .run(context -> assertThat(context).hasNotFailed().hasSingleBean(ProductionConfigValidator.class));
    }

    @Test
    void severalInstancesNeedATlsRedisOrAnExplicitSingleInstance(){
        assertThat(ProductionConfigValidator.validateSharedState("redis", "rediss://:pw@redis.example.test:6380", false)).isEmpty();
        assertThat(ProductionConfigValidator.validateSharedState("memory", "", true)).as("one instance, said so").isEmpty();

        assertThat(ProductionConfigValidator.validateSharedState("redis", "redis://redis.example.test:6379", false))
            .singleElement().asString().contains("REDIS_URL").contains("rediss://");
        assertThat(ProductionConfigValidator.validateSharedState("redis", "redis://redis:6379", false, true)).as("said to be on a private network").isEmpty();
        assertThat(ProductionConfigValidator.validateSharedState("redis", "http://redis:6379", false, true)).hasSize(1);
        assertThat(ProductionConfigValidator.validateSharedState("redis", "", false)).hasSize(1);
        assertThat(ProductionConfigValidator.validateSharedState("memory", "", false))
            .singleElement().asString().contains("RATE_LIMIT_SINGLE_INSTANCE");
        assertThat(ProductionConfigValidator.validateSharedState("caffeine", "", true)).singleElement().asString().contains("RATE_LIMIT_STORE");
    }

    @Test
    void theRedisPasswordIsNeverReported(){
        runner.withPropertyValues(SAFE).withPropertyValues("spring.profiles.active=prod", "app.redis.url=redis://:hunter2-secret@redis.example.test:6379")
            .run(context -> {
                assertThat(context).hasFailed();
                String message = rootMessage(context.getStartupFailure());
                assertThat(message).contains("REDIS_URL").doesNotContain("hunter2-secret");
            });
    }

    @Test
    void theCheckOnlyRunsInProd(){
        runner.withPropertyValues("app.cors.allowed-origins=http://localhost:3000", "app.frontend-url=http://localhost:3000")
            .run(context -> assertThat(context).hasNotFailed().doesNotHaveBean(ProductionConfigValidator.class));
    }

    @Test
    void unsafeValuesStopTheStartAndOnlyPropertyNamesAreReported(){
        runner.withPropertyValues(SAFE).withPropertyValues("spring.profiles.active=prod",
                "app.cors.allowed-origins=http://localhost:3000", "app.frontend-url=http://secret-host.example.test",
                "app.require-ssl=false", "spring.jpa.show-sql=true", "server.tomcat.remoteip.internal-proxies=.*")
            .run(context -> {
                assertThat(context).hasFailed();
                String message = rootMessage(context.getStartupFailure());
                assertThat(message).contains("CORS_ALLOWED_ORIGIN", "FRONTEND_URL", "app.require-ssl", "spring.jpa.show-sql", "TRUSTED_PROXIES");
                assertThat(message).doesNotContain("secret-host", "localhost:3000");
            });
    }

    @Test
    void originRules(){
        assertThat(problems("https://app.example.test")).isEmpty();
        assertThat(problems("https://localhost")).isNotEmpty();
        assertThat(problems("https://127.0.0.1")).isNotEmpty();
        assertThat(problems("http://app.example.test")).isNotEmpty();
        assertThat(problems("https://a.example.test,https://b.example.test")).isNotEmpty();
        assertThat(problems("*")).isNotEmpty();
        assertThat(problems("")).isNotEmpty();
    }

    private static java.util.List<String> problems(String origin){
        return ProductionConfigValidator.validate(origin, "https://app.example.test", true, false, "10\\.0\\.0\\.5");
    }

    private static String rootMessage(Throwable failure){
        Throwable t = failure;
        while (t.getCause() != null){
            t = t.getCause();
        }
        return t.getMessage();
    }
}

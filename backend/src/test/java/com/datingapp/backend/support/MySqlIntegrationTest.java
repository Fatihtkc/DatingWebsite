package com.datingapp.backend.support;

import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Full application context against a real MySQL in Docker (Testcontainers), with the schema built by
 * Flyway and checked by Hibernate (ddl-auto=validate). Uses the "test" profile, so no secrets,
 * Firebase or AWS are needed.
 *
 * Only for *IT classes (run by `./mvnw verify`). Every class with this annotation shares one cached
 * context and one container.
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.TYPE)
@SpringBootTest
@ActiveProfiles("test")
@Import(MySqlTestcontainersConfig.class)
public @interface MySqlIntegrationTest {
}

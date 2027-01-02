package com.datingapp.backend.support;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * A throw-away MySQL 8.0 (Docker) wired into Spring through {@code @ServiceConnection}: the datasource
 * URL, user and password come from the container and override any configured values. The schema is
 * created by Flyway from src/main/resources/db/migration, exactly as in a new environment.
 *
 * Requires a running Docker daemon. Without one the tests fail loudly; they are never skipped silently.
 */
@TestConfiguration(proxyBeanMethods = false)
public class MySqlTestcontainersConfig {

    /** Kept in one place so every MySQL-backed test uses the same server version. */
    public static final DockerImageName MYSQL_IMAGE = DockerImageName.parse(System.getProperty("mysql.image", "mysql:8.0"));

    @Bean
    @ServiceConnection
    MySQLContainer<?> mysqlContainer(){
        return inMemory(new MySQLContainer<>(MYSQL_IMAGE));
    }

    /** Data in memory and no binary log: the migrations of a new database take a second instead of half a minute. */
    public static <C extends MySQLContainer<?>> C inMemory(C container){
        container.withTmpFs(java.util.Map.of("/var/lib/mysql", "rw"));
        container.withCommand("--skip-log-bin");
        return container;
    }
}

package com.datingapp.backend.seed;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Properties;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Runs the synthetic seed once the application has started, only with the {@code seed} profile and
 * {@code app.seed.enabled=true}, and only after {@link SeedGuard} has accepted the database. Started by
 * {@code frontend/e2e/stack/stack.ps1 up -Seed} as a second, short-lived process on the E2E database.
 * <p>
 * The seed's own staff accounts and the shared password of the synthetic members are written to
 * {@code app.seed.credentials-file} (the stack passes a file in the gitignored {@code e2e/.run/}), never logged. When
 * the file already names a password for an account that exists, it is kept.
 */
@Slf4j
@Component
@Profile("seed")
@ConditionalOnProperty(name = "app.seed.enabled", havingValue = "true")
@RequiredArgsConstructor
public class SeedRunner implements ApplicationRunner {

    private final SyntheticDataSeeder seeder;
    private final JdbcTemplate jdbc;
    private final Environment environment;
    private final ConfigurableApplicationContext context;

    @Value("${spring.datasource.url}")
    private String datasourceUrl;
    @Value("${app.seed.allowed-databases:soulm_e2e}")
    private List<String> allowedDatabases;
    @Value("${app.seed.developer-database:false}")
    private boolean developerDatabase;
    @Value("${app.seed.photos-dir:seed/photos}")
    private String photosDir;
    @Value("${app.seed.credentials-file:}")
    private String credentialsFile;
    @Value("${app.seed.users:500}")
    private int users;
    @Value("${app.seed.mutual-pairs:520}")
    private int mutualPairs;
    @Value("${app.seed.extra-likes:2600}")
    private int extraLikes;
    @Value("${app.seed.conversations:400}")
    private int conversations;
    @Value("${app.seed.complaints:110}")
    private int complaints;
    @Value("${app.seed.exit:true}")
    private boolean exitWhenDone;

    @Override
    public void run(ApplicationArguments args){
        guard();

        long started = System.nanoTime();
        Path credentialsPath = credentialsFile.isBlank() ? null : Path.of(credentialsFile);
        SyntheticDataSeeder.Credentials known = read(credentialsPath);
        SyntheticDataSeeder.Settings settings = new SyntheticDataSeeder.Settings(users, mutualPairs, extraLikes, conversations, 10, 18,
            complaints, 20261222L, Path.of(photosDir).toAbsolutePath());
        SyntheticDataSeeder.Credentials credentials = seeder.run(settings, known);
        write(credentialsPath, credentials);

        StringBuilder report = new StringBuilder("Synthetic seed finished in ")
            .append((System.nanoTime() - started) / 1_000_000_000).append(" s:");
        for (Map.Entry<String, Long> entry : seeder.report().entrySet()){
            report.append(System.lineSeparator()).append("  ").append(entry.getKey()).append(": ").append(entry.getValue());
        }
        log.info(report.toString());
        if (credentialsPath != null){
            log.info("Seed credentials are in {} (local only, never commit it).", credentialsPath.toAbsolutePath());
        }

        if (exitWhenDone){
            System.exit(SpringApplication.exit(context, () -> 0));
        }
    }

    /** Refuses anything but an approved, local test database (see {@link SeedGuard}). */
    void guard(){
        long foreign = 0;
        for (String table : List.of("users", "moderators", "managers")){
            foreign += jdbc.queryForList("SELECT email FROM " + table, String.class).stream().filter(email -> !SeedGuard.isTestAddress(email)).count();
        }
        SeedGuard.check(Arrays.asList(environment.getActiveProfiles()), true, datasourceUrl, allowedDatabases, foreign, developerDatabase);
    }

    private static SyntheticDataSeeder.Credentials read(Path file){
        if (file == null || !Files.isRegularFile(file)){
            return new SyntheticDataSeeder.Credentials(null, null, null);
        }
        Properties properties = new Properties();
        try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)){
            properties.load(reader);
        } catch (IOException e){
            throw new IllegalStateException("The seed credentials file could not be read", e);
        }
        return new SyntheticDataSeeder.Credentials(properties.getProperty("moderator.password"), properties.getProperty("manager.password"),
            properties.getProperty("members.password"));
    }

    private static void write(Path file, SyntheticDataSeeder.Credentials credentials){
        if (file == null){
            log.warn("No app.seed.credentials-file: the seed accounts' passwords are not kept anywhere.");
            return;
        }
        Properties properties = new Properties();
        properties.setProperty("moderator.email", SyntheticDataSeeder.MODERATOR_EMAIL);
        properties.setProperty("manager.email", SyntheticDataSeeder.MANAGER_EMAIL);
        properties.setProperty("members.example", SyntheticPeople.emailOf(1));
        if (credentials.moderatorPassword() != null){
            properties.setProperty("moderator.password", credentials.moderatorPassword());
        }
        if (credentials.managerPassword() != null){
            properties.setProperty("manager.password", credentials.managerPassword());
        }
        properties.setProperty("members.password", credentials.memberPassword());
        try{
            Files.createDirectories(file.toAbsolutePath().getParent());
            try (Writer writer = Files.newBufferedWriter(file, StandardCharsets.UTF_8)){
                properties.store(writer, "SoulM synthetic seed: local test accounts. Do not commit or share.");
            }
        } catch (IOException e){
            throw new IllegalStateException("The seed credentials file could not be written", e);
        }
    }
}

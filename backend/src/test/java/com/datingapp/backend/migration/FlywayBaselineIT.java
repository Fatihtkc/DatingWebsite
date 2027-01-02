package com.datingapp.backend.migration;

import com.datingapp.backend.support.MySqlTestcontainersConfig;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.FlywayException;
import org.flywaydb.core.api.MigrationInfo;
import org.flywaydb.core.api.output.MigrateResult;
import org.flywaydb.core.api.MigrationState;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.init.ScriptUtils;
import org.testcontainers.mysql.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Proves the adoption strategy for databases that existed before Flyway (docs/database/flyway.md):
 * an existing, non-empty schema without a history table is baselined at version 1,
 * V1 is not executed again, and the later migrations are applied.
 * Existing rows are preserved.
 * An empty schema is created by applying every migration.
 * `clean` can never wipe a database.
 *
 * The Flyway settings below mirror spring.flyway.* in application.properties; keep them in step.
 */
@Testcontainers
class FlywayBaselineIT {

    /** The newest migration version; update it with every new migration. */
    static final String LATEST = "17";

    @Container
    private static final MySQLContainer MYSQL = MySqlTestcontainersConfig.inMemory(new MySQLContainer(MySqlTestcontainersConfig.MYSQL_IMAGE))
        .withUsername("root").withPassword("test-only");

    @Test
    void existingDatabaseIsBaselinedWithoutTouchingTablesOrData() throws Exception {
        String url = createDatabase("legacy_schema");

        // A database as Hibernate's ddl-auto=update left it: full schema, real rows, no Flyway history.
        try (Connection connection = DriverManager.getConnection(url, "root", "test-only")){
            ScriptUtils.executeSqlScript(connection, new ClassPathResource("db/migration/V1__baseline_schema.sql"));
            try (Statement statement = connection.createStatement()){
                statement.executeUpdate("""
                    INSERT INTO users (id, username, email, password, approved, banned, confirmed, personality_score, location_point)
                    VALUES (42, 'existing_member', 'existing@example.test', 'hash', b'1', b'0', b'0', 0,
                            ST_SRID(POINT(28.97, 41.00), 4326))
                    """);
            }
        }
        int tablesBefore = countTables(url, "legacy_schema");

        MigrateResult result = flyway(url).migrate();

        assertThat(result.migrationsExecuted)
        .as("V1 must be baselined, every later migration must execute")
        .isEqualTo(Integer.parseInt(LATEST) - 1);
        Flyway migratedFlyway = flyway(url);

        MigrationInfo current = migratedFlyway.info().current();
        assertThat(current.getVersion().getVersion()).isEqualTo(LATEST);

        assertThat(migratedFlyway.info().applied())
            .anySatisfy(migration -> {
                assertThat(migration.getVersion().getVersion()).isEqualTo("1");
                assertThat(migration.getType().isBaseline()).isTrue();
            });

        assertThat(migratedFlyway.info().applied())
            .anySatisfy(migration -> {
                assertThat(migration.getVersion().getVersion()).isEqualTo("2");
            });

        assertThat(migratedFlyway.info().applied())
            .anySatisfy(migration -> {
                assertThat(migration.getVersion().getVersion()).isEqualTo(LATEST);
                assertThat(migration.getState()).isEqualTo(MigrationState.SUCCESS);
            });
        assertThat(countTables(url, "legacy_schema")).as("only flyway_schema_history, account_emails (V5), file_deletions (V6), push_devices (V12), push_device_challenges (V13), photo_reviews (V14) the four login tables of V16 and account_decisions (V17) are added; no existing table is dropped").isEqualTo(tablesBefore + 11);
        assertThat(singleString(url, "SELECT username FROM users WHERE id = 42")).isEqualTo("existing_member");
    }

    @Test
    void emptyDatabaseIsCreatedFromAllMigrations() throws Exception {
        String url = createDatabase("fresh_schema");

        MigrateResult result = flyway(url).migrate();

        assertThat(result.migrationsExecuted).isEqualTo(Integer.parseInt(LATEST));
        assertThat(flyway(url).info().current().getVersion().getVersion()).isEqualTo(LATEST);
        assertThat(flyway(url).info().current().getType().isBaseline()).isFalse();
        assertThat(countTables(url, "fresh_schema")).as("28 tables of the application + flyway_schema_history").isEqualTo(29);
    }

    /**
     * The local dev database was built by ddl-auto=update and lacks keys V1 declares.
     * V3 adds exactly the missing ones and revokes the refresh tokens that predate account binding.
     */
    @Test
    void aDriftedDatabaseGetsTheMissingKeysAndItsOldSessionsRevoked() throws Exception {
        String url = createDatabase("drifted_schema");

        try (Connection connection = DriverManager.getConnection(url, "root", "test-only")){
            ScriptUtils.executeSqlScript(connection, new ClassPathResource("db/migration/V1__baseline_schema.sql"));
            try (Statement statement = connection.createStatement()){
                // As the dev database looks: no UNIQUE keys on e-mail, username and staff phone.
                statement.executeUpdate("ALTER TABLE users DROP INDEX UK6dotkott2kjsp8vw4d0m25fb7, DROP INDEX UKr43af9ap4edm43mmtq01oddj6");
                statement.executeUpdate("ALTER TABLE moderators DROP INDEX UK97fmhw4ymusmxlnofbsf12q9x, DROP INDEX UKq4aemt0j4v89r2omfdc99rklj");
                statement.executeUpdate("ALTER TABLE managers DROP INDEX UK9t1pttj95csyjl4it8lxgl7jj, DROP INDEX UKswrj50u5pdxlks1jh54175n38");
                statement.executeUpdate("""
                    INSERT INTO refresh_tokens (token_hash, subject, family_id, expiry_date, revoked, created_at)
                    VALUES ('old-session-hash', 'someone@example.test', 'family-old', NOW(6) + INTERVAL 1 DAY, b'0', NOW(6))
                    """);
                // Members V4 must move to exactly 18 years ago (synthetic data only), and one it must leave alone.
                statement.executeUpdate("""
                    INSERT INTO users (id, birth_date, username, email, password, approved, banned, confirmed, personality_score, location_point) VALUES
                      (1, NULL, 'no_birth_date', 'a@example.test', 'hash', b'1', b'0', b'0', 0, ST_SRID(POINT(29, 41), 4326)),
                      (2, CURDATE() - INTERVAL 15 YEAR, 'minor', 'b@example.test', 'hash', b'1', b'0', b'0', 0, ST_SRID(POINT(29, 41), 4326)),
                      (3, '1990-05-17', 'adult', 'c@example.test', 'hash', b'1', b'0', b'0', 0, ST_SRID(POINT(29, 41), 4326)),
                      (4, '1990-05-17', 'shouty', '  Shouty@Example.TEST', 'hash', b'1', b'0', b'0', 0, ST_SRID(POINT(29, 41), 4326))
                    """);
                // V5 must normalise these and register every account.
                statement.executeUpdate("INSERT INTO moderators (id, email, phone, password, role, image_url) VALUES (7, 'Staff@Example.TEST', '+1', 'hash', 'MODERATOR',"
                    + " 'http://localhost:8080/uploads/3f2b8c1e-9d4a-4b6e-8f10-2a3b4c5d6e7f.jpg')");
                // V7 must leave these exactly as they are: not a stored upload, and already relative.
                statement.executeUpdate("INSERT INTO managers (id, email, phone, password, role, image_url) VALUES"
                    + " (8, 'm1@example.test', '+2', 'hash', 'MANAGER', 'https://tracker.example/pixel.gif'),"
                    + " (9, 'm2@example.test', '+3', 'hash', 'MANAGER', '/uploads/00000000-0000-4000-8000-000000000000.png'),"
                    + " (10, 'm3@example.test', '+4', 'hash', 'MANAGER', NULL)");
                statement.executeUpdate("""
                    INSERT INTO refresh_tokens (token_hash, subject, family_id, expiry_date, revoked, created_at)
                    VALUES ('mixed-case-hash', 'Shouty@Example.TEST', 'family-mixed', NOW(6) + INTERVAL 1 DAY, b'0', NOW(6))
                    """);
                // V12: a stored single FCM token must become a device of its member.
                statement.executeUpdate("INSERT INTO notification_settings (user_id, fcm_token, like_notifications_enabled, match_notifications_enabled,"
                    + " message_notifications_enabled) VALUES (3, 'old-device-token', b'1', b'1', b'1')");
                // V11: an older member reset token must name its account (USER and its user id).
                statement.executeUpdate("INSERT INTO token (hash_token, user_id, type, expiry_date) VALUES ('old-reset-hash', 3, 'PASSWORD_RESET', NOW(6) + INTERVAL 1 HOUR)");
                // V10: an older complaint must become OPEN with no resolution, and keep everything else.
                statement.executeUpdate("INSERT INTO complaints (id, complainant_id, complained_id, reason, complaint_date)"
                    + " VALUES (60, 3, 4, 'an older complaint', '2026-01-01 10:00:00')");
                // V9: a conversation (users 3 and 4) whose flags were never written; user 4 has an unread message
                // from 3, user 3 has read everything. An old "image" message with typed content must stay as it is.
                statement.executeUpdate("INSERT INTO conversations (id, user1_id, user2_id, created_at, user1has_unread, user2has_unread)"
                    + " VALUES (50, 3, 4, NOW(6), NULL, NULL)");
                statement.executeUpdate("INSERT INTO messages (conversation_id, sender_id, content, sent_at, is_image, is_read) VALUES"
                    + " (50, 3, 'unread by 4', NOW(6), b'0', b'0'),"
                    + " (50, 4, 'read by 3', NOW(6), b'0', b'1'),"
                    + " (50, 4, '/uploads/typed-by-a-client.jpg', NOW(6), b'1', b'1')");
            }
        }

        flyway(url).migrate();

        for(String key : new String[]{
                "users.UK6dotkott2kjsp8vw4d0m25fb7", "users.UKr43af9ap4edm43mmtq01oddj6",
                "moderators.UK97fmhw4ymusmxlnofbsf12q9x", "moderators.UKq4aemt0j4v89r2omfdc99rklj",
                "managers.UK9t1pttj95csyjl4it8lxgl7jj", "managers.UKswrj50u5pdxlks1jh54175n38",
                "users.idx_users_location_point"}){
            String[] parts = key.split("\\.");
            assertThat(singleString(url, "SELECT COUNT(DISTINCT index_name) FROM information_schema.statistics WHERE table_schema = 'drifted_schema'"
                    + " AND table_name = '" + parts[0] + "' AND index_name = '" + parts[1] + "'"))
                .as(key).isEqualTo("1");
        }
        assertThat(singleString(url, "SELECT revoked + 0 FROM refresh_tokens WHERE token_hash = 'old-session-hash'"))
            .as("sessions from before account binding are revoked").isEqualTo("1");
        assertThat(singleString(url, "SELECT COUNT(*) FROM information_schema.columns WHERE table_schema = 'drifted_schema'"
                + " AND column_name = 'token_version' AND table_name IN ('users', 'moderators', 'managers')"))
            .isEqualTo("3");

        // V4: dates of birth.
        assertThat(singleString(url, "SELECT COUNT(*) FROM users WHERE id IN (1, 2) AND birth_date = CURDATE() - INTERVAL 18 YEAR"))
            .as("missing and under-18 dates moved to exactly 18 years ago").isEqualTo("2");
        assertThat(singleString(url, "SELECT birth_date FROM users WHERE id = 3")).as("adults untouched").isEqualTo("1990-05-17");
        assertThat(singleString(url, "SELECT is_nullable FROM information_schema.columns WHERE table_schema = 'drifted_schema'"
                + " AND table_name = 'users' AND column_name = 'birth_date'")).isEqualTo("NO");

        // V4: A9 widths.
        assertThat(singleString(url, "SELECT GROUP_CONCAT(CONCAT(table_name, '.', column_name, '=', character_maximum_length)"
                + " ORDER BY table_name, column_name) FROM information_schema.columns WHERE table_schema = 'drifted_schema'"
                + " AND ((table_name = 'complaints' AND column_name = 'reason') OR (table_name = 'users' AND column_name IN"
                + " ('hobbies', 'location', 'weekend_plans', 'age_preference', 'distance_preference')))"))
            .isEqualTo("complaints.reason=1000,users.age_preference=500,users.distance_preference=500,"
                + "users.hobbies=1000,users.location=500,users.weekend_plans=500");

        // V5: normalised addresses and subjects, and one registry row per account.
        assertThat(singleString(url, "SELECT email FROM users WHERE id = 4")).isEqualTo("shouty@example.test");
        assertThat(singleString(url, "SELECT email FROM moderators WHERE id = 7")).isEqualTo("staff@example.test");
        assertThat(singleString(url, "SELECT subject FROM refresh_tokens WHERE token_hash = 'mixed-case-hash'")).isEqualTo("shouty@example.test");
        assertThat(singleString(url, "SELECT GROUP_CONCAT(CONCAT(account_type, ':', account_id, ':', email) ORDER BY account_type, account_id)"
                + " FROM account_emails"))
            .isEqualTo("MANAGER:8:m1@example.test,MANAGER:9:m2@example.test,MANAGER:10:m3@example.test,"
                + "MODERATOR:7:staff@example.test,USER:1:a@example.test,USER:2:b@example.test,USER:3:c@example.test,"
                + "USER:4:shouty@example.test");

        // V7: only the recognised absolute staff URL became relative; nothing else changed; no URL was lost.
        assertThat(singleString(url, "SELECT image_url FROM moderators WHERE id = 7"))
            .isEqualTo("/uploads/3f2b8c1e-9d4a-4b6e-8f10-2a3b4c5d6e7f.jpg");
        assertThat(singleString(url, "SELECT image_url FROM managers WHERE id = 8")).isEqualTo("https://tracker.example/pixel.gif");
        assertThat(singleString(url, "SELECT image_url FROM managers WHERE id = 9")).isEqualTo("/uploads/00000000-0000-4000-8000-000000000000.png");
        assertThat(singleString(url, "SELECT COUNT(*) FROM managers WHERE id = 10 AND image_url IS NULL")).isEqualTo("1");
        assertThat(singleString(url, "SELECT (SELECT COUNT(image_url) FROM moderators) + (SELECT COUNT(image_url) FROM managers)"))
            .as("non-null staff image URLs before (3) and after").isEqualTo("3");

        // V9: unread flags derived from the messages; no message changed; old typed "photos" are not photo messages.
        assertThat(singleString(url, "SELECT CONCAT(user1has_unread + 0, ',', user2has_unread + 0) FROM conversations WHERE id = 50"))
            .as("user 3 (user1) read everything, user 4 (user2) has one unread").isEqualTo("0,1");
        assertThat(singleString(url, "SELECT COUNT(*) FROM messages WHERE conversation_id = 50")).isEqualTo("3");
        assertThat(singleString(url, "SELECT COUNT(*) FROM messages WHERE image_url IS NOT NULL")).isEqualTo("0");
        assertThat(singleString(url, "SELECT COUNT(DISTINCT index_name) FROM information_schema.statistics WHERE table_schema = 'drifted_schema'"
                + " AND table_name = 'messages' AND index_name IN ('uk_messages_image_url', 'idx_messages_conversation_unread')")).isEqualTo("2");

        // V12: the old token is a device now, with its hash; the old column is kept as it was.
        assertThat(singleString(url, "SELECT CONCAT(user_id, ':', token, ':', token_hash = SHA2('old-device-token', 256)) FROM push_devices"))
            .isEqualTo("3:old-device-token:1");
        assertThat(singleString(url, "SELECT fcm_token FROM notification_settings WHERE user_id = 3")).isEqualTo("old-device-token");

        // V11: existing reset tokens belong to their member; the columns are NOT NULL from now on.
        assertThat(singleString(url, "SELECT CONCAT(account_type, ':', account_id, ':', user_id) FROM token WHERE hash_token = 'old-reset-hash'"))
            .isEqualTo("USER:3:3");
        assertThat(singleString(url, "SELECT GROUP_CONCAT(CONCAT(column_name, '=', is_nullable) ORDER BY column_name) FROM information_schema.columns"
                + " WHERE table_schema = 'drifted_schema' AND table_name = 'token' AND column_name IN ('account_type', 'account_id', 'user_id')"))
            .isEqualTo("account_id=NO,account_type=NO,user_id=YES");

        // V10: existing complaints are OPEN, unresolved, otherwise unchanged.
        assertThat(singleString(url, "SELECT CONCAT(status, '|', reason, '|', complaint_date, '|', COALESCE(resolved_at, '-'), '|', COALESCE(resolved_by_id, '-'))"
                + " FROM complaints WHERE id = 60")).isEqualTo("OPEN|an older complaint|2026-01-01 10:00:00.000000|-|-");
        // V14: an existing complaint is about a member (PROFILE) and names no chat message.
        assertThat(singleString(url, "SELECT CONCAT(category, '|', IFNULL(message_id, '-')) FROM complaints WHERE id = 60")).isEqualTo("PROFILE|-");
    }

    @Test
    void cleanIsDisabled() throws Exception {
        String url = createDatabase("clean_guard");
        flyway(url).migrate();

        assertThatThrownBy(() -> flyway(url).clean()).isInstanceOf(FlywayException.class);
        assertThat(countTables(url, "clean_guard")).isEqualTo(29);
    }

    /** Same settings as spring.flyway.* in application.properties. */
    private static Flyway flyway(String url){
        return Flyway.configure()
            .dataSource(url, "root", "test-only")
            .locations("classpath:db/migration")
            .baselineOnMigrate(true)
            .baselineVersion("1")
            .baselineDescription("Existing schema adopted by Flyway")
            .cleanDisabled(true)
            .validateOnMigrate(true)
            .load();
    }

    private static String createDatabase(String name) throws SQLException {
        try (Connection connection = DriverManager.getConnection(MYSQL.getJdbcUrl(), "root", "test-only");
             Statement statement = connection.createStatement()){
            statement.executeUpdate("CREATE DATABASE " + name);
        }
        return MYSQL.getJdbcUrl().replaceFirst("/[^/?]+(\\?|$)", "/" + name + "$1");
    }

    private static int countTables(String url, String schema) throws SQLException {
        return Integer.parseInt(singleString(url,
            "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema = '" + schema + "'"));
    }

    private static String singleString(String url, String sql) throws SQLException {
        try (Connection connection = DriverManager.getConnection(url, "root", "test-only");
             Statement statement = connection.createStatement();
             ResultSet resultSet = statement.executeQuery(sql)){
            resultSet.next();
            return resultSet.getString(1);
        }
    }
}

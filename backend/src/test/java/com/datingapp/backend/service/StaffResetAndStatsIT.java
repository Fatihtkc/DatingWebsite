package com.datingapp.backend.service;

import com.datingapp.backend.dto.stats.UserStatsDTO;
import com.datingapp.backend.support.MySqlIntegrationTest;

import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.security.crypto.password.PasswordEncoder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * F12 against MySQL with real commits: a staff account can reset its password through the same e-mail link as a
 * member (V11), which ends its sessions and every other pending link; removing a staff account or changing its
 * address leaves no usable link; the statistics count members only and give the average age in completed years.
 */
@MySqlIntegrationTest
class StaffResetAndStatsIT {

    @Autowired private TokenService tokenService;
    @Autowired private ManagerService managerService;
    @Autowired private UserStatsService statsService;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private Clock clock;

    private String suffix;
    private long moderator;
    private String moderatorEmail;

    @BeforeEach
    void createModerator(){
        removeTestData();
        suffix = UUID.randomUUID().toString().substring(0, 8);
        moderatorEmail = "f12-mod-" + suffix + "@example.test";
        moderator = insert("INSERT INTO moderators (email, phone, password, role, first_name, last_name) VALUES (?, ?, ?, 'MODERATOR', 'Mod', 'Test')",
            moderatorEmail, "+94" + suffix, passwordEncoder.encode("OldPassword1234"));
        jdbc.update("INSERT INTO account_emails (email, account_type, account_id) VALUES (?, 'MODERATOR', ?)", moderatorEmail, moderator);
        jdbc.update("INSERT INTO refresh_tokens (token_hash, subject, family_id, expiry_date, revoked, created_at, account_type, account_id) "
            + "VALUES (?, ?, 'f12-family', NOW(6) + INTERVAL 1 DAY, b'0', NOW(6), 'MODERATOR', ?)", "f12-refresh-" + suffix, moderatorEmail, moderator);
    }

    @AfterEach
    void removeTestData(){
        jdbc.update("DELETE FROM token WHERE account_type IN ('MODERATOR', 'MANAGER') AND account_id IN (SELECT id FROM moderators WHERE email LIKE 'f12-%')");
        jdbc.update("DELETE FROM refresh_tokens WHERE token_hash LIKE 'f12-%'");
        jdbc.update("DELETE FROM account_emails WHERE email LIKE 'f12-%'");
        jdbc.update("DELETE FROM moderators WHERE email LIKE 'f12-%'");
        jdbc.update("DELETE FROM users WHERE username LIKE 'f12\\_%'");
    }

    @Test
    void aModeratorResetsTheirPasswordThroughTheEmailLink(){
        assertThat(tokenService.createPasswordResetToken(moderatorEmail, "link-" + suffix, Duration.ofMinutes(15))).isTrue();
        assertThat(tokenService.createPasswordResetToken(moderatorEmail, "older-link-" + suffix, Duration.ofMinutes(15))).isTrue();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM token WHERE account_type = 'MODERATOR' AND account_id = ? AND user_id IS NULL",
            Long.class, moderator)).isEqualTo(2);

        tokenService.resetPassword("link-" + suffix, "NewPassword12345");

        String hash = jdbc.queryForObject("SELECT password FROM moderators WHERE id = ?", String.class, moderator);
        assertThat(passwordEncoder.matches("NewPassword12345", hash)).isTrue();
        assertThat(jdbc.queryForObject("SELECT token_version FROM moderators WHERE id = ?", Integer.class, moderator)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT revoked + 0 FROM refresh_tokens WHERE token_hash = ?", Integer.class, "f12-refresh-" + suffix)).isOne();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM token WHERE account_type = 'MODERATOR' AND account_id = ?", Long.class, moderator))
            .as("the other link is gone too").isZero();
        assertThatThrownBy(() -> tokenService.resetPassword("older-link-" + suffix, "AnotherPassword123")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void anUnknownAddressStoresNothing(){
        assertThat(tokenService.createPasswordResetToken("f12-nobody-" + suffix + "@example.test", "x-" + suffix, Duration.ofMinutes(15))).isFalse();
    }

    @Test
    void removingAModeratorLeavesNoUsableLink(){
        tokenService.createPasswordResetToken(moderatorEmail, "fired-" + suffix, Duration.ofMinutes(15));

        managerService.fireModerator(moderator);

        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM token WHERE account_type = 'MODERATOR' AND account_id = ?", Long.class, moderator)).isZero();
        assertThatThrownBy(() -> tokenService.resetPassword("fired-" + suffix, "NewPassword12345")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void theAverageAgeIsInCompletedYearsAndDeletedAccountsAreNotCounted(){
        LocalDate today = LocalDate.now(clock);
        jdbc.update("UPDATE users SET deleted_at = NOW(6) WHERE username LIKE 'f12\\_%'");
        UserStatsDTO before = statsService.getStats();

        // 30 today and 29 (turns 30 tomorrow): mean 29.5. The old YEAR() difference made both 30.
        insertMember("thirty", today.minusYears(30));
        insertMember("twenty_nine", today.minusYears(30).plusDays(1));
        long gone = insertMember("gone", today.minusYears(80));
        jdbc.update("UPDATE users SET deleted_at = NOW(6) WHERE id = ?", gone);

        UserStatsDTO after = statsService.getStats();

        assertThat(after.getTotalUsers()).as("the tombstone is not a member").isEqualTo(before.getTotalUsers() + 2);
        long others = before.getTotalUsers();
        double expected = before.getAverageAge() == null ? 29.5 : (before.getAverageAge() * others + 30 + 29) / (others + 2);
        assertThat(after.getAverageAge()).isCloseTo(expected, org.assertj.core.data.Offset.offset(0.001));
    }

    private long insertMember(String name, LocalDate birthDate){
        String username = "f12_" + name + "_" + suffix;
        return insert("INSERT INTO users (birth_date, username, email, password, approved, banned, confirmed, personality_score, role, location_point) "
            + "VALUES (?, ?, ?, 'x', b'1', b'0', b'0', 0, 'USER', ST_SRID(POINT(29, 41), 4326))",
            Date.valueOf(birthDate), username, username.replace('_', '-') + "@example.test");
    }

    private long insert(String sql, Object... args){
        KeyHolder keys = new GeneratedKeyHolder();
        jdbc.update(connection -> {
            PreparedStatement ps = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS);
            for(int i = 0; i < args.length; i++){
                ps.setObject(i + 1, args[i]);
            }
            return ps;
        }, keys);
        return keys.getKey().longValue();
    }
}

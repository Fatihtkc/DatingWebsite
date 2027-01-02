package com.datingapp.backend.seed;

import com.datingapp.backend.enums.LoginStep;
import com.datingapp.backend.dto.LoginRequestDTO;
import com.datingapp.backend.dto.user.NearbyUserDTO;
import com.datingapp.backend.enums.ModerationStatus;
import com.datingapp.backend.enums.Role;
import com.datingapp.backend.records.NearbyFilter;
import com.datingapp.backend.service.LoginService;
import com.datingapp.backend.service.PushNotificationService;
import com.datingapp.backend.service.UserService;
import com.datingapp.backend.support.MySqlTestcontainersConfig;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The synthetic seed on MySQL, through the real services: a small run twice (nothing duplicated, the seed's own
 * passwords kept), relational integrity, approved photos only through the moderation service (each with its record
 * in photo_reviews by the seed moderator), seeded people on Discover with approved photos only, the moderation queues
 * filled, and the seed staff accounts logging in with the generated passwords. The runner itself is off here
 * (app.seed.enabled=false); SeedGuardTest covers its refusals. Everything seeded is removed afterwards, because the
 * MySQL container is shared with the other ITs.
 */
@SpringBootTest
@ActiveProfiles({"test", "seed"})
@Import(MySqlTestcontainersConfig.class)
@TestPropertySource(properties = {"file.upload-dir=target/seed-it-uploads", "app.seed.enabled=false"})
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class SyntheticSeedIT {

    private static final String SEED = "%@" + SyntheticPeople.DOMAIN;

    @Autowired private SyntheticDataSeeder seeder;
    @Autowired private UserService userService;
    @Autowired private LoginService loginService;
    @Autowired private JdbcTemplate jdbc;

    @MockitoBean private PushNotificationService pushService;

    private final SyntheticDataSeeder.Settings settings =
        new SyntheticDataSeeder.Settings(40, 25, 60, 10, 3, 5, 8, 20261222L, Path.of("seed/photos").toAbsolutePath());

    @Test
    void aSmallSeedRunsTwiceWithoutDuplicatesAndKeepsEveryRuleOfTheApplication(){
        SyntheticDataSeeder.Credentials first = seeder.run(settings, new SyntheticDataSeeder.Credentials(null, null, null));
        Map<String, Long> afterFirst = seeder.report();

        assertThat(first.moderatorPassword()).hasSize(24).matches(".*[A-Z].*").matches(".*[a-z].*").matches(".*\\d.*");
        assertThat(first.managerPassword()).hasSize(24).isNotEqualTo(first.moderatorPassword());
        assertThat(afterFirst.get("members")).isEqualTo(40);
        assertThat(afterFirst.get("matches")).isPositive();
        assertThat(afterFirst.get("messages")).isPositive();
        assertThat(afterFirst.get("complaints")).isPositive();
        assertThat(afterFirst.get("notifications")).as("written by the like, match and message services").isPositive();
        assertThat(afterFirst.get("photos approved")).isPositive();

        // Again, with the credentials the runner would have kept in its file.
        SyntheticDataSeeder.Credentials second = seeder.run(settings, first);
        assertThat(seeder.report()).as("nothing is created twice").isEqualTo(afterFirst);
        assertThat(second).isEqualTo(first);

        assertRelationalIntegrity();
        assertPhotosWentThroughModeration();
        assertSeededPeopleAreOnDiscoverWithApprovedPhotosOnly();
        assertStaffAccountsWork(first);
    }

    private void assertRelationalIntegrity(){
        assertThat(count("SELECT COUNT(*) FROM users WHERE email LIKE ? AND (shorter_bio IS NULL OR shorter_bio NOT LIKE '%(Synthetic test profile)')", SEED))
            .as("every seeded profile says it is synthetic").isZero();
        assertThat(count("SELECT COUNT(*) FROM matches m JOIN users u ON u.id = m.user1_id WHERE u.email LIKE ? AND ("
                + "NOT EXISTS (SELECT 1 FROM user_likes l WHERE l.liker_id = m.user1_id AND l.liked_id = m.user2_id) OR "
                + "NOT EXISTS (SELECT 1 FROM user_likes l WHERE l.liker_id = m.user2_id AND l.liked_id = m.user1_id) OR m.user1_id >= m.user2_id)", SEED))
            .as("every match rests on two likes and stores the smaller id first").isZero();
        assertThat(count("SELECT COUNT(*) FROM messages x JOIN conversations c ON c.id = x.conversation_id JOIN users u ON u.id = x.sender_id "
                + "WHERE u.email LIKE ? AND x.sender_id NOT IN (c.user1_id, c.user2_id)", SEED))
            .as("every message is sent by a member of its conversation").isZero();
        assertThat(count("SELECT COUNT(*) FROM messages x JOIN conversations c ON c.id = x.conversation_id JOIN users u ON u.id = x.sender_id "
                + "WHERE u.email LIKE ? AND NOT EXISTS (SELECT 1 FROM matches m WHERE m.user1_id = c.user1_id AND m.user2_id = c.user2_id)", SEED))
            .as("messages only between matched members").isZero();
        assertThat(count("SELECT COUNT(*) FROM complaints c JOIN users u ON u.id = c.complainant_id WHERE u.email LIKE ? AND c.complainant_id = c.complained_id", SEED))
            .as("nobody reports themselves").isZero();
        assertThat(count("SELECT COUNT(*) FROM account_emails WHERE email LIKE ?", SEED)).as("every account is registered")
            .isEqualTo(count("SELECT COUNT(*) FROM users WHERE email LIKE ?", SEED) + 2);
    }

    private void assertPhotosWentThroughModeration(){
        long moderator = count("SELECT id FROM moderators WHERE email = ?", SyntheticDataSeeder.MODERATOR_EMAIL);
        assertThat(count("SELECT COUNT(*) FROM user_images i JOIN users u ON u.id = i.user_id WHERE u.email LIKE ? AND i.moderation_status = 'APPROVED' "
                + "AND NOT EXISTS (SELECT 1 FROM photo_reviews r WHERE r.image_id = i.id AND r.decision = 'APPROVED' AND r.reviewer_type = 'MODERATOR' AND r.reviewer_id = ?)",
                SEED, moderator))
            .as("no seeded photo is approved without the seed moderator's recorded decision").isZero();
        assertThat(count("SELECT COUNT(*) FROM user_images i JOIN users u ON u.id = i.user_id WHERE u.email LIKE ? AND i.reviewed_by_id IS NULL AND i.moderation_status <> 'PENDING'", SEED))
            .isZero();
    }

    private void assertSeededPeopleAreOnDiscoverWithApprovedPhotosOnly(){
        Long viewer = jdbc.queryForObject("SELECT id FROM users WHERE email LIKE ? AND approved = TRUE AND banned = FALSE AND location LIKE 'Istanbul%' ORDER BY id LIMIT 1",
            Long.class, SEED);
        List<NearbyUserDTO> nearby = userService.getNearbyUsers(viewer, 100, NearbyFilter.NONE, PageRequest.of(0, 50)).getContent();
        assertThat(nearby).as("seeded members nearby").isNotEmpty();
        assertThat(nearby).flatExtracting(NearbyUserDTO::getImages).isNotEmpty()
            .allSatisfy(image -> assertThat(image.getModerationStatus()).isEqualTo(ModerationStatus.APPROVED));
        assertThat(nearby).extracting(NearbyUserDTO::getId).doesNotContain(viewer);
    }

    private void assertStaffAccountsWork(SyntheticDataSeeder.Credentials credentials){
        assertThat(loginService.login(login(SyntheticDataSeeder.MODERATOR_EMAIL, credentials.moderatorPassword()), "203.0.113.70", null).challenge().step())
            .isEqualTo(LoginStep.TOTP_SETUP);
        assertThat(loginService.login(login(SyntheticDataSeeder.MANAGER_EMAIL, credentials.managerPassword()), "203.0.113.71", null).challenge().step())
            .isEqualTo(LoginStep.TOTP_SETUP);
        assertThat(loginService.login(login(SyntheticPeople.emailOf(1), credentials.memberPassword()), "203.0.113.72", null).session().getRole())
            .isEqualTo(Role.USER);
    }

    private static LoginRequestDTO login(String email, String password){
        LoginRequestDTO dto = new LoginRequestDTO();
        dto.setEmail(email);
        dto.setPassword(password);
        return dto;
    }

    private long count(String sql, Object... args){
        Long value = jdbc.queryForObject(sql, Long.class, args);
        return value == null ? 0 : value;
    }

    @AfterAll
    void removeTheSeed(){
        jdbc.update("DELETE FROM complaint_images WHERE complaint_id IN (SELECT id FROM complaints WHERE complainant_id IN (SELECT id FROM users WHERE email LIKE ?))", SEED);
        jdbc.update("DELETE FROM complaints WHERE complainant_id IN (SELECT id FROM users WHERE email LIKE ?)", SEED);
        jdbc.update("DELETE FROM file_deletions");
        jdbc.update("DELETE FROM users WHERE email LIKE ?", SEED);
        jdbc.update("DELETE FROM moderators WHERE email LIKE ?", SEED);
        jdbc.update("DELETE FROM managers WHERE email LIKE ?", SEED);
        jdbc.update("DELETE FROM account_emails WHERE email LIKE ?", SEED);
        jdbc.update("DELETE FROM email_verifications WHERE email LIKE ?", SEED);
        jdbc.update("DELETE FROM refresh_tokens WHERE subject LIKE ?", SEED);
        jdbc.update("DELETE FROM login_attempts WHERE identifier LIKE ? OR identifier LIKE '203.0.113.7%'", SEED);
    }
}

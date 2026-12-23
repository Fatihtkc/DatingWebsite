package com.datingapp.backend.service;

import com.datingapp.backend.dto.JwtResponseDTO;
import com.datingapp.backend.enums.Role;
import com.datingapp.backend.exception.InvalidPasswordException;
import com.datingapp.backend.exception.InvalidRefreshTokenException;
import com.datingapp.backend.exception.UniqueConstraintViolationException;
import com.datingapp.backend.security.AccessTokenAuthenticator;
import com.datingapp.backend.security.CustomUserDetails;
import com.datingapp.backend.security.JwtUtil;
import com.datingapp.backend.support.MySqlIntegrationTest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Phase 5 end to end against MySQL with real commits: a member cannot take a staff e-mail (S3, also with
 * different letter case), and changing a password ends every older access and refresh token at once while
 * the new pair works. Not @Transactional; rows are removed afterwards.
 */
@MySqlIntegrationTest
class SessionSecurityIT {

    private static final String PASSWORD = "OldPassword123";

    @Autowired private UserService userService;
    @Autowired private RefreshTokenService refreshTokenService;
    @Autowired private AccessTokenAuthenticator authenticator;
    @Autowired private JwtUtil jwtUtil;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private JdbcTemplate jdbc;

    private String suffix;
    private String memberEmail;
    private String staffEmail;
    private long memberId;

    @BeforeEach
    void createAccounts(){
        suffix = UUID.randomUUID().toString().substring(0, 8);
        memberEmail = "member-" + suffix + "@example.test";
        staffEmail = "staff-" + suffix + "@example.test";

        jdbc.update("INSERT INTO users (birth_date, username, email, password, approved, banned, confirmed, personality_score, role, location_point) "
                + "VALUES ('1990-01-01', ?, ?, ?, b'1', b'0', b'0', 0, 'USER', ST_SRID(POINT(29.0, 41.0), 4326))",
            "member_" + suffix, memberEmail, passwordEncoder.encode(PASSWORD));
        memberId = jdbc.queryForObject("SELECT id FROM users WHERE email = ?", Long.class, memberEmail);

        jdbc.update("INSERT INTO moderators (email, phone, password, role) VALUES (?, ?, 'not-a-real-hash', 'MODERATOR')",
            staffEmail, "+90-" + suffix);
    }

    @AfterEach
    void removeTestData(){
        jdbc.update("DELETE FROM refresh_tokens WHERE subject IN (?, ?)", memberEmail, staffEmail);
        jdbc.update("DELETE FROM users WHERE email = ?", memberEmail);
        jdbc.update("DELETE FROM moderators WHERE email = ?", staffEmail);
    }

    @Test
    void aMemberCannotSignUpWithAStaffEmailInAnyLetterCase(){
        assertThatThrownBy(() -> userService.checkUser(staffEmail, "newcomer_" + suffix))
            .isInstanceOf(UniqueConstraintViolationException.class);
        assertThatThrownBy(() -> userService.checkUser(staffEmail.toUpperCase(), "newcomer_" + suffix))
            .isInstanceOf(UniqueConstraintViolationException.class);
    }

    @Test
    void changingThePasswordEndsEveryOlderTokenAndTheNewPairWorks(){
        CustomUserDetails before = new CustomUserDetails(memberId, memberEmail, "unused", Role.USER, false, 0);
        String oldAccess = jwtUtil.generateJwtToken(before);
        String oldRefresh = refreshTokenService.create(before);
        assertThat(authenticator.authenticate(oldAccess)).as("valid before the change").isPresent();

        JwtResponseDTO fresh = userService.changeOwnPassword(memberId, PASSWORD, "NewPassword1234");

        assertThat(jdbc.queryForObject("SELECT token_version FROM users WHERE id = ?", Integer.class, memberId)).isEqualTo(1);
        assertThat(authenticator.authenticate(oldAccess)).as("old access token").isEmpty();
        assertThatThrownBy(() -> refreshTokenService.refresh(oldRefresh)).isInstanceOf(InvalidRefreshTokenException.class);

        assertThat(authenticator.authenticate(fresh.getToken())).as("new access token").isPresent();
        assertThat(refreshTokenService.refresh(fresh.getRefreshToken()).accessToken()).isNotBlank();
    }

    @Test
    void aWrongCurrentPasswordChangesNothing(){
        assertThatThrownBy(() -> userService.changeOwnPassword(memberId, "WrongPassword1", "NewPassword1234"))
            .isInstanceOf(InvalidPasswordException.class);

        assertThat(jdbc.queryForObject("SELECT token_version FROM users WHERE id = ?", Integer.class, memberId)).isZero();
    }
}
